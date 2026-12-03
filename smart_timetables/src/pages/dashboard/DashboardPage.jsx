import { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useAuth } from '../../hooks/useAuth';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Spinner from '../../components/common/Spinner';
import ExcelImportModal from '../../components/excel/ExcelImportModal';
import {
  CalendarDays,
  Users,
  GraduationCap,
  DoorOpen,
  BookOpen,
  ArrowRight,
  CheckCircle2,
  Sparkles,
  GitBranch,
  FileSpreadsheet,
} from 'lucide-react';
import teacherService from '../../services/teacherService';
import masterService from '../../services/masterService';
import subjectService from '../../services/subjectService';
import timetableService from '../../services/timetableService';

export const DashboardPage = () => {
  const { user, isTeacher } = useAuth();
  const { t } = useTranslation();
  const [counts, setCounts] = useState({
    teachers: 0,
    classes: 0,
    rooms: 0,
    subjects: 0,
    versions: 0,
  });
  const [loading, setLoading] = useState(true);
  const [excelModalOpen, setExcelModalOpen] = useState(false);

  const fetchCounts = async () => {
    try {
      const [teachersData, classesData, roomsData, subjectsData, versionsData] =
        await Promise.allSettled([
          teacherService.getTeachers({ size: 1 }),
          masterService.getClasses(null, { size: 1 }),
          masterService.getRooms({ size: 1 }),
          subjectService.getSubjects({ size: 1 }),
          timetableService.getVersions(null, { size: 1 }),
        ]);

      setCounts({
        teachers:
          teachersData.status === 'fulfilled'
            ? teachersData.value.totalElements || teachersData.value.length || 0
            : 0,
        classes:
          classesData.status === 'fulfilled'
            ? classesData.value.totalElements || classesData.value.length || 0
            : 0,
        rooms:
          roomsData.status === 'fulfilled'
            ? roomsData.value.totalElements || roomsData.value.length || 0
            : 0,
        subjects:
          subjectsData.status === 'fulfilled'
            ? subjectsData.value.totalElements || subjectsData.value.length || 0
            : 0,
        versions:
          versionsData.status === 'fulfilled'
            ? versionsData.value.totalElements || versionsData.value.length || 0
            : 0,
      });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchCounts();
  }, []);

  const statCards = [
    {
      title: t('dashboard.totalTeachers'),
      count: counts.teachers,
      icon: Users,
      color: 'bg-indigo-500 text-white',
      link: '/teachers',
    },
    {
      title: t('dashboard.classGroups'),
      count: counts.classes,
      icon: GraduationCap,
      color: 'bg-emerald-500 text-white',
      link: '/classes',
    },
    {
      title: t('dashboard.roomsLabs'),
      count: counts.rooms,
      icon: DoorOpen,
      color: 'bg-amber-500 text-white',
      link: '/rooms',
    },
    {
      title: t('dashboard.subjects'),
      count: counts.subjects,
      icon: BookOpen,
      color: 'bg-sky-500 text-white',
      link: '/subjects',
    },
  ];

  return (
    <div className="space-y-6">
      <PageHeader
        title={t('dashboard.welcome', { name: user?.fullName || 'Administrator' })}
        subtitle={t('dashboard.subtitle')}
      >
        <Link to="/timetable">
          <Button variant="primary" icon={CalendarDays}>
            {t('dashboard.openViewer')}
          </Button>
        </Link>
      </PageHeader>

      <div className="rounded-3xl bg-linear-to-r from-indigo-700 via-indigo-800 to-slate-900 p-6 sm:p-8 text-white shadow-xl relative overflow-hidden">
        <div className="max-w-2xl relative z-10">
          <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-white/10 text-white text-xs font-semibold backdrop-blur-md mb-4 border border-white/10">
            <CheckCircle2 className="w-3.5 h-3.5 text-emerald-400" />
            {t('dashboard.activeTermBadge')}
          </div>
          <h2 className="text-2xl sm:text-3xl font-black tracking-tight mb-2 sinhala-tamil-safe">
            {t('dashboard.heroTitle')}
          </h2>
          <p className="text-indigo-100 text-sm leading-relaxed mb-6 sinhala-tamil-safe">
            {t('dashboard.heroDesc')}
          </p>
          <div className="flex flex-wrap gap-3">
            {!isTeacher() && (
              <Link to="/generate">
                <Button variant="secondary" className="bg-white text-indigo-900 hover:bg-slate-100 font-bold">
                  <Sparkles className="w-4 h-4 mr-1.5" />
                  {t('dashboard.generateBtn')}
                </Button>
              </Link>
            )}
            <Link to="/timetable">
              <Button variant="outline" className="text-white border-white/30 hover:bg-white/10">
                {t('dashboard.viewTimetableBtn')}
                <ArrowRight className="w-4 h-4 ml-1" />
              </Button>
            </Link>
            <Link to="/versions">
              <Button variant="outline" className="text-white border-white/30 hover:bg-white/10">
                <GitBranch className="w-4 h-4 mr-1.5" />
                {t('dashboard.versionsBtn')}
              </Button>
            </Link>
          </div>
        </div>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        {statCards.map((stat) => {
          const Icon = stat.icon;
          return (
            <Link
              key={stat.title}
              to={stat.link}
              className="p-5 rounded-2xl bg-white border border-slate-200/80 shadow-xs hover:shadow-md hover:border-slate-300 transition-all flex items-center justify-between group"
            >
              <div>
                <div className="text-xs font-bold uppercase tracking-wider text-slate-400 mb-1">
                  {stat.title}
                </div>
                <div className="text-2xl font-black text-slate-900">
                  {loading ? <Spinner size="sm" /> : stat.count}
                </div>
              </div>
              <div
                className={`w-12 h-12 rounded-2xl flex items-center justify-center shadow-md ${stat.color} group-hover:scale-105 transition-transform`}
              >
                <Icon className="w-6 h-6" />
              </div>
            </Link>
          );
        })}
      </div>

      {!isTeacher() && (
        <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="flex items-start gap-3">
            <div className="w-11 h-11 rounded-2xl bg-emerald-50 text-emerald-700 flex items-center justify-center shrink-0">
              <FileSpreadsheet className="w-6 h-6" aria-hidden="true" />
            </div>
            <div>
              <h3 className="text-sm font-bold text-slate-900">{t('dashboard.excelTitle')}</h3>
              <p className="text-xs text-slate-500 mt-0.5">{t('dashboard.excelDesc')}</p>
            </div>
          </div>
          <Button variant="outline" icon={FileSpreadsheet} onClick={() => setExcelModalOpen(true)}>
            {t('dashboard.excelBtn')}
          </Button>
        </div>
      )}

      <ExcelImportModal
        isOpen={excelModalOpen}
        onClose={() => setExcelModalOpen(false)}
        onImportComplete={fetchCounts}
      />
    </div>
  );
};

export default DashboardPage;
