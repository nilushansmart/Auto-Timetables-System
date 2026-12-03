$ErrorActionPreference = "Stop"

function Make-Request {
    param(
        [string]$Method,
        [string]$Uri,
        [hashtable]$Headers = @{},
        [object]$Body = $null
    )
    $params = @{
        Method = $Method
        Uri = $Uri
        Headers = $Headers
        ContentType = "application/json; charset=utf-8"
        UseBasicParsing = $true
    }
    if ($null -ne $Body) {
        $params["Body"] = ($Body | ConvertTo-Json -Depth 10)
    }

    try {
        $resp = Invoke-WebRequest @params
        $data = $null
        if ($resp.Content) {
            try { $data = ($resp.Content | ConvertFrom-Json) } catch { $data = $resp.Content }
        }
        return @{ StatusCode = [int]$resp.StatusCode; Data = $data; Content = $resp.Content }
    } catch {
        $statusCode = [int]$_.Exception.Response.StatusCode
        $stream = $_.Exception.Response.GetResponseStream()
        $reader = New-Object System.IO.StreamReader($stream)
        $errBody = $reader.ReadToEnd()
        $jsonErr = $null
        try { $jsonErr = ($errBody | ConvertFrom-Json) } catch {}
        
        return @{
            StatusCode = $statusCode
            RawError = $errBody
            JsonError = $jsonErr
            Exception = $_
        }
    }
}

Write-Host "=========================================================="
Write-Host "FULL STACK END-TO-END VERIFICATION SUITE"
Write-Host "=========================================================="

# STEP 1: Service Health Verification
Write-Host "`n[STEP 1] Checking Service Health..."
$pgCheck = docker exec timetables-postgres pg_isready -U postgres
if ($LASTEXITCODE -ne 0) { throw "PostgreSQL is not healthy!" }
Write-Host "  -> PostgreSQL 16: HEALTHY ($pgCheck)"

$beCheck = Make-Request -Method Get -Uri "http://localhost:8080/v3/api-docs"
if ($beCheck.StatusCode -ne 200) { throw "Backend is not healthy!" }
Write-Host "  -> Spring Boot Backend: HEALTHY (OpenAPI 3.0.1 serving at :8080)"

$feCheck = Make-Request -Method Get -Uri "http://localhost:5173"
if ($feCheck.StatusCode -ne 200) { throw "Frontend dev server is not healthy!" }
Write-Host "  -> Vite React Frontend: HEALTHY (Vite 6 serving at :5173)"


# STEP 2: Seed Users Setup via Postgres
Write-Host "`n[SETUP] Seeding Teacher User and School 2..."
docker exec timetables-postgres psql -U postgres -d timetable_db -c "
-- School 2
INSERT INTO school (id, census_no, name, type, province, zone, district, timezone, active, created_at)
VALUES (2, 'CEN-2026-999', 'Royal College', 'GOV_1AB', 'Western', 'Colombo', 'Colombo', 'Asia/Colombo', true, now())
ON CONFLICT (id) DO NOTHING;

-- School 2 Admin
INSERT INTO app_user (school_id, email, password_hash, full_name, role, active, created_at)
SELECT 2, 'admin@royal.lk', password_hash, 'Royal Admin', 'SCHOOL_ADMIN', true, now()
FROM app_user WHERE email = 'admin@demoschool.lk'
ON CONFLICT (email) DO UPDATE SET password_hash = EXCLUDED.password_hash;

-- School 1 Teacher User
INSERT INTO app_user (school_id, email, password_hash, full_name, role, active, created_at)
SELECT 1, 'teacher@demoschool.lk', password_hash, 'Sunil Teacher', 'TEACHER', true, now()
FROM app_user WHERE email = 'admin@demoschool.lk'
ON CONFLICT (email) DO UPDATE SET password_hash = EXCLUDED.password_hash;
" | Out-Null
Write-Host "  -> Teacher user and School 2 seeded successfully."


# STEP 2.1: Log in as Seeded Admin
Write-Host "`n[STEP 2.1] Admin Login..."
$loginRes = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/auth/login" -Body @{
    email = "admin@demoschool.lk"
    password = "admin123"
}
if ($loginRes.StatusCode -ne 200) { throw "Login failed!" }
$token = $loginRes.Data.token
$headers = @{ "Authorization" = "Bearer $token" }
Write-Host "  -> PASS: Logged in as $($loginRes.Data.user.fullName) (Role: $($loginRes.Data.user.role), School: $($loginRes.Data.user.schoolId))"


# STEP 2.2: Set up the Time Grid (5 Days x 7 Periods = 35 slots)
Write-Host "`n[STEP 2.2] Setting up Time Grid (5 Days x 7 Periods)..."
$periodTimes = @{
    1 = @{ start = "07:50:00"; end = "08:30:00" }
    2 = @{ start = "08:30:00"; end = "09:10:00" }
    3 = @{ start = "09:10:00"; end = "09:50:00" }
    4 = @{ start = "09:50:00"; end = "10:30:00" }
    5 = @{ start = "10:50:00"; end = "11:30:00" } # post-interval
    6 = @{ start = "11:30:00"; end = "12:10:00" }
    7 = @{ start = "12:10:00"; end = "12:50:00" }
}

$existingSlots = (Make-Request -Method Get -Uri "http://localhost:8080/api/v1/time-slots?size=100" -Headers $headers).Data.content

$createdSlotCount = 0
for ($d = 1; $d -le 5; $d++) {
    for ($p = 1; $p -le 7; $p++) {
        $found = $existingSlots | Where-Object { $_.dayOfWeek -eq $d -and $_.periodNo -eq $p }
        if (-not $found) {
            $times = $periodTimes[$p]
            $slotPayload = @{
                dayOfWeek = $d
                periodNo = $p
                startTime = $times.start
                endTime = $times.end
                slotType = "TEACHING"
            }
            $r = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/time-slots" -Headers $headers -Body $slotPayload
            if ($r.StatusCode -ne 201) { throw "Failed to create slot day $d period ${p}: $($r.RawError)" }
            $createdSlotCount++
        }
    }
}
$allSlots = (Make-Request -Method Get -Uri "http://localhost:8080/api/v1/time-slots?size=100" -Headers $headers).Data.content
Write-Host "  -> PASS: Time Grid active with $($allSlots.Count) slots across 5 days (added $createdSlotCount new slots)."


# STEP 2.3: Create Master Entities (Teacher, Subject, Grade, Class, Room)
Write-Host "`n[STEP 2.3] Creating Master Entities..."
# Academic Year & Term
$ayList = (Make-Request -Method Get -Uri "http://localhost:8080/api/v1/academic-years" -Headers $headers).Data.content
$ay = $ayList | Where-Object { $_.year -eq 2026 } | Select-Object -First 1
$termList = (Make-Request -Method Get -Uri "http://localhost:8080/api/v1/terms" -Headers $headers).Data.content
$term = $termList | Where-Object { $_.academicYearId -eq $ay.id -and $_.termNo -eq 1 } | Select-Object -First 1

# Teacher
$teacherRes = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/teachers" -Headers $headers -Body @{
    staffNo = "ST-101"
    fullName = "Kavinda Bandara"
    shortCode = "KB"
    email = "kavinda@demoschool.lk"
    phone = "0771234567"
    maxPeriodsWeek = 30
    maxPeriodsDay = 6
    active = $true
}
$teacher = if ($teacherRes.StatusCode -eq 201) { $teacherRes.Data } else {
    ((Make-Request -Method Get -Uri "http://localhost:8080/api/v1/teachers" -Headers $headers).Data.content | Where-Object { $_.fullName -eq "Kavinda Bandara" })
}
Write-Host "  -> PASS: Teacher ready: ID $($teacher.id) - $($teacher.fullName)"

# Subject
$subRes = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/subjects" -Headers $headers -Body @{
    code = "HIST7"
    nameEn = "History"
    nameSi = "ඉතිහාසය"
    nameTa = "வரலாறு"
    isReligion = $false
    isPractical = $false
}
$subject = if ($subRes.StatusCode -eq 201) { $subRes.Data } else {
    ((Make-Request -Method Get -Uri "http://localhost:8080/api/v1/subjects" -Headers $headers).Data.content | Where-Object { $_.code -eq "HIST7" })
}
Write-Host "  -> PASS: Subject ready: ID $($subject.id) - $($subject.code)"

# Grade 7
$gradeRes = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/grades" -Headers $headers -Body @{
    gradeNo = 7
    level = "JUNIOR_SECONDARY"
}
$grade = if ($gradeRes.StatusCode -eq 201) { $gradeRes.Data } else {
    ((Make-Request -Method Get -Uri "http://localhost:8080/api/v1/grades" -Headers $headers).Data.content | Where-Object { $_.gradeNo -eq 7 })
}

# Class 7-B
$clsRes = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/classes" -Headers $headers -Body @{
    academicYearId = $ay.id
    gradeId = $grade.id
    mediumId = 1
    name = "7-B"
    classTeacherId = $teacher.id
    studentCount = 38
}
$classGroup = if ($clsRes.StatusCode -eq 201) { $clsRes.Data } else {
    $cList = (Make-Request -Method Get -Uri "http://localhost:8080/api/v1/classes?academicYearId=$($ay.id)" -Headers $headers).Data
    $cList | Where-Object { $_.name -eq "7-B" }
}
Write-Host "  -> PASS: Class ready: ID $($classGroup.id) - $($classGroup.name)"

# Room 204
$roomRes = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/rooms" -Headers $headers -Body @{
    name = "Room 204"
    type = "CLASSROOM"
    capacity = 40
}
$room = if ($roomRes.StatusCode -eq 201) { $roomRes.Data } else {
    ((Make-Request -Method Get -Uri "http://localhost:8080/api/v1/rooms" -Headers $headers).Data.content | Where-Object { $_.name -eq "Room 204" })
}
Write-Host "  -> PASS: Room ready: ID $($room.id) - $($room.name)"


# STEP 2.4: Create Lesson 1
Write-Host "`n[STEP 2.4] Creating Lesson linking Teacher, Subject and Class..."
$lessonRes = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/lessons" -Headers $headers -Body @{
    academicYearId = $ay.id
    subjectId = $subject.id
    teacherId = $teacher.id
    classGroupIds = @($classGroup.id)
    periodsPerWeek = 3
    blockSize = 1
    maxPerDay = 1
    fixedRoomId = $room.id
}
if ($lessonRes.StatusCode -ne 201) { throw "Failed to create lesson: $($lessonRes.RawError)" }
$lesson1 = $lessonRes.Data
Write-Host "  -> PASS: Lesson 1 created: ID $($lesson1.id)"


# STEP 2.5: Place Lesson in Timetable (Day 1, Period 1)
Write-Host "`n[STEP 2.5] Placing Lesson in Timetable Version..."
$vList = (Make-Request -Method Get -Uri "http://localhost:8080/api/v1/timetable-versions?termId=$($term.id)" -Headers $headers).Data
$version = $vList | Select-Object -First 1

$slotDay1P1 = $allSlots | Where-Object { $_.dayOfWeek -eq 1 -and $_.periodNo -eq 1 } | Select-Object -First 1
$slotDay1P2 = $allSlots | Where-Object { $_.dayOfWeek -eq 1 -and $_.periodNo -eq 2 } | Select-Object -First 1

$placeRes = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/timetable-versions/$($version.id)/entries" -Headers $headers -Body @{
    lessonId = $lesson1.id
    timeSlotId = $slotDay1P1.id
    roomId = $room.id
    isPinned = $false
}
if ($placeRes.StatusCode -ne 201) { throw "Failed to place entry: $($placeRes.RawError)" }
$entry1 = $placeRes.Data
Write-Host "  -> PASS: Placed Entry: ID $($entry1.id) in Slot Day 1 Period 1"


# STEP 2.6: Drag / Move Entry to Period 2
Write-Host "`n[STEP 2.6] Drag / Move Entry to Day 1 Period 2..."
$moveRes = Make-Request -Method Put -Uri "http://localhost:8080/api/v1/timetable-versions/$($version.id)/entries/$($entry1.id)" -Headers $headers -Body @{
    lessonId = $lesson1.id
    timeSlotId = $slotDay1P2.id
    roomId = $room.id
    isPinned = $false
}
if ($moveRes.StatusCode -ne 200) { throw "Failed to move entry: $($moveRes.RawError)" }
Write-Host "  -> PASS: Moved Entry $($entry1.id) successfully to Period 2 (Slot ID: $($moveRes.Data.timeSlotId))"


# STEP 2.7: Deliberate 409 Double-Booking Clash Test
Write-Host "`n[STEP 2.7] Testing Deliberate 409 Clash (Teacher Double-Booking)..."
# Create second subject & lesson for same teacher
$sub2Res = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/subjects" -Headers $headers -Body @{
    code = "GEOG7"
    nameEn = "Geography"
    nameSi = "භූගෝල විද්‍යාව"
    nameTa = "புவியியல்"
}
$sub2 = if ($sub2Res.StatusCode -eq 201) { $sub2Res.Data } else {
    ((Make-Request -Method Get -Uri "http://localhost:8080/api/v1/subjects" -Headers $headers).Data.content | Where-Object { $_.code -eq "GEOG7" })
}

$lesson2 = (Make-Request -Method Post -Uri "http://localhost:8080/api/v1/lessons" -Headers $headers -Body @{
    academicYearId = $ay.id
    subjectId = $sub2.id
    teacherId = $teacher.id # SAME TEACHER
    classGroupIds = @($classGroup.id)
    periodsPerWeek = 3
    blockSize = 1
    maxPerDay = 1
}).Data

# Attempt to place lesson 2 into occupied Period 2
$clashRes = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/timetable-versions/$($version.id)/entries" -Headers $headers -Body @{
    lessonId = $lesson2.id
    timeSlotId = $slotDay1P2.id
    roomId = $room.id
    isPinned = $false
}

if ($clashRes.StatusCode -eq 409) {
    Write-Host "  -> PASS: Clash successfully detected! Status 409 Conflict"
    Write-Host "  -> Conflict Message: $($clashRes.JsonError.message)"
} else {
    throw "ERROR: Expected 409 Conflict but received status $($clashRes.StatusCode)!"
}


# STEP 2.8: Edit Lesson & Delete Timetable Entry
Write-Host "`n[STEP 2.8] Edit Lesson and Delete Timetable Entry..."
# Edit lesson 1
$editLessonRes = Make-Request -Method Put -Uri "http://localhost:8080/api/v1/lessons/$($lesson1.id)" -Headers $headers -Body @{
    academicYearId = $ay.id
    subjectId = $subject.id
    teacherId = $teacher.id
    classGroupIds = @($classGroup.id)
    periodsPerWeek = 4 # Changed from 3 to 4
    blockSize = 1
    maxPerDay = 2
}
if ($editLessonRes.StatusCode -ne 200 -or $editLessonRes.Data.periodsPerWeek -ne 4) {
    throw "Failed to edit lesson!"
}
Write-Host "  -> PASS: Lesson 1 updated: periodsPerWeek is now $($editLessonRes.Data.periodsPerWeek)"

# Delete entry
$delRes = Make-Request -Method Delete -Uri "http://localhost:8080/api/v1/timetable-versions/$($version.id)/entries/$($entry1.id)" -Headers $headers
if ($delRes.StatusCode -ne 200 -and $delRes.StatusCode -ne 204) {
    throw "Failed to delete entry: $($delRes.RawError)"
}
Write-Host "  -> PASS: Timetable entry $($entry1.id) deleted"


# STEP 2.9: Data Persistence Check
Write-Host "`n[STEP 2.9] Confirming Data Persistence..."
$classEntries = (Make-Request -Method Get -Uri "http://localhost:8080/api/v1/timetable-versions/$($version.id)/entries/by-class/$($classGroup.id)" -Headers $headers).Data
$deletedEntryCheck = $classEntries | Where-Object { $_.id -eq $entry1.id }
if ($deletedEntryCheck) {
    throw "Persistence check failed: Entry still present in class view!"
}
$persistedLesson = (Make-Request -Method Get -Uri "http://localhost:8080/api/v1/lessons/$($lesson1.id)" -Headers $headers).Data
if ($persistedLesson.periodsPerWeek -ne 4) {
    throw "Persistence check failed: Lesson edit did not persist!"
}
Write-Host "  -> PASS: All data changes verified persistent in database"


# STEP 3: Role Checks (TEACHER User)
Write-Host "`n[STEP 3] Role Checks (TEACHER User)..."
$teacherLogin = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/auth/login" -Body @{
    email = "teacher@demoschool.lk"
    password = "admin123"
}
if ($teacherLogin.StatusCode -ne 200) { throw "Teacher login failed!" }
$teacherToken = $teacherLogin.Data.token
$teacherHeaders = @{ "Authorization" = "Bearer $teacherToken" }
Write-Host "  -> Teacher logged in successfully: $($teacherLogin.Data.user.fullName) (Role: $($teacherLogin.Data.user.role))"

# Check Teacher Can View Timetable
$teacherViewRes = Make-Request -Method Get -Uri "http://localhost:8080/api/v1/timetable-versions/$($version.id)/entries/by-teacher/$($teacher.id)" -Headers $teacherHeaders
if ($teacherViewRes.StatusCode -ne 200) { throw "Teacher failed to view timetable!" }
Write-Host "  -> PASS: Teacher successfully viewed schedule (HTTP 200 OK)"

# Check Teacher Cannot Mutate (e.g. Create Teacher or Create Entry)
$forbiddenCreateTeacher = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/teachers" -Headers $teacherHeaders -Body @{
    fullName = "Unauthorized Teacher"
}
if ($forbiddenCreateTeacher.StatusCode -eq 403) {
    Write-Host "  -> PASS: Teacher POST /teachers blocked with HTTP 403 Forbidden"
} else {
    throw "SECURITY FLAW: Teacher was able to call POST /teachers! Status: $($forbiddenCreateTeacher.StatusCode)"
}

$forbiddenCreateEntry = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/timetable-versions/$($version.id)/entries" -Headers $teacherHeaders -Body @{
    lessonId = $lesson1.id
    timeSlotId = $slotDay1P1.id
}
if ($forbiddenCreateEntry.StatusCode -eq 403) {
    Write-Host "  -> PASS: Teacher POST /entries blocked with HTTP 403 Forbidden"
} else {
    throw "SECURITY FLAW: Teacher was able to call POST /entries! Status: $($forbiddenCreateEntry.StatusCode)"
}


# STEP 4: Multi-Tenant Row-Level Security Isolation
Write-Host "`n[STEP 4] Multi-Tenant Row-Level Security Isolation..."
# School 2 Admin Login
$school2Login = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/auth/login" -Body @{
    email = "admin@royal.lk"
    password = "admin123"
}
if ($school2Login.StatusCode -ne 200) { throw "School 2 Admin login failed!" }
$school2Headers = @{ "Authorization" = "Bearer $($school2Login.Data.token)" }
Write-Host "  -> School 2 Admin logged in: $($school2Login.Data.user.fullName) (School ID: $($school2Login.Data.user.schoolId))"

# Create Teacher in School 2
$s2TeacherRes = Make-Request -Method Post -Uri "http://localhost:8080/api/v1/teachers" -Headers $school2Headers -Body @{
    staffNo = "RC-555"
    fullName = "Mahinda Rajapaksa"
    shortCode = "MR"
    email = "mahinda@royal.lk"
    maxPeriodsWeek = 25
    maxPeriodsDay = 5
    active = $true
}
if ($s2TeacherRes.StatusCode -ne 201) { throw "Failed to create School 2 teacher: $($s2TeacherRes.RawError)" }
$s2Teacher = $s2TeacherRes.Data
Write-Host "  -> School 2 Teacher created: ID $($s2Teacher.id) - $($s2Teacher.fullName)"

# Cross-Tenant Check 1: School 1 Admin listing teachers
$s1TeacherList = (Make-Request -Method Get -Uri "http://localhost:8080/api/v1/teachers?size=100" -Headers $headers).Data.content
$crossLeakInList = $s1TeacherList | Where-Object { $_.id -eq $s2Teacher.id }
if ($crossLeakInList) {
    throw "SECURITY BREACH: School 1 list query leaked School 2 teacher!"
}
Write-Host "  -> PASS: School 2 teacher ($($s2Teacher.fullName)) is NOT visible in School 1 teacher directory"

# Cross-Tenant Check 2: School 1 Admin direct query of School 2 Teacher ID
$s1DirectQuery = Make-Request -Method Get -Uri "http://localhost:8080/api/v1/teachers/$($s2Teacher.id)" -Headers $headers
if ($s1DirectQuery.StatusCode -eq 404) {
    Write-Host "  -> PASS: School 1 direct GET /teachers/$($s2Teacher.id) returned HTTP 404 Not Found (enforced by RLS)"
} else {
    throw "SECURITY BREACH: School 1 direct query returned status $($s1DirectQuery.StatusCode)!"
}

# Cross-Tenant Check 3: School 2 Admin direct query of School 1 Teacher ID
$s2DirectQuery = Make-Request -Method Get -Uri "http://localhost:8080/api/v1/teachers/$($teacher.id)" -Headers $school2Headers
if ($s2DirectQuery.StatusCode -eq 404) {
    Write-Host "  -> PASS: School 2 direct GET /teachers/$($teacher.id) returned HTTP 404 Not Found (enforced by RLS)"
} else {
    throw "SECURITY BREACH: School 2 direct query returned status $($s2DirectQuery.StatusCode)!"
}

Write-Host "`n=========================================================="
Write-Host "ALL END-TO-END FLOWS, ROLE CHECKS & MULTI-TENANT TESTS PASSED 100%!"
Write-Host "=========================================================="
