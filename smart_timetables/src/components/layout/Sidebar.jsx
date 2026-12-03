import { NavLink } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useAuth } from '../../hooks/useAuth';
import {
  CalendarDays,
  LayoutGrid,
  Clock,
  Users,
  GraduationCap,
  BookOpen,
  DoorOpen,
  Layers,
  Calendar,
  Sparkles,
  GitBranch,
  Building2,
  PlusCircle,
  CreditCard,
  DatabaseBackup,
  UserCheck,
  ClipboardList,
  BarChart3,
  CalendarCheck,
  Compass,
  AlertTriangle,
  X,
} from 'lucide-react';

export const Sidebar = ({ isOpen, onClose }) => {
  const { hasRole, isPlatformAdmin, isZonalOfficer } = useAuth();
  const { t } = useTranslation();

  const navItems = [
    {
      label: t('nav.zonalOverview'),
      to: '/zonal',
      icon: Compass,
      roles: ['ZONAL_OFFICER'],
    },
    {
      label: t('nav.zonalSchools'),
      to: '/zonal/schools',
      icon: Building2,
      roles: ['ZONAL_OFFICER'],
    },
    {
      label: t('nav.zonalAttention'),
      to: '/zonal/attention',
      icon: AlertTriangle,
      roles: ['ZONAL_OFFICER'],
    },
    {
      label: t('nav.platformSchools'),
      to: '/platform/schools',
      icon: Building2,
      roles: ['PLATFORM_ADMIN'],
    },
    {
      label: t('nav.platformNewSchool'),
      to: '/platform/schools/new',
      icon: PlusCircle,
      roles: ['PLATFORM_ADMIN'],
    },
    {
      label: t('nav.platformPlans'),
      to: '/platform/plans',
      icon: CreditCard,
      roles: ['PLATFORM_ADMIN'],
    },
    {
      label: t('nav.platformDataTools'),
      to: '/platform/data-tools',
      icon: DatabaseBackup,
      roles: ['PLATFORM_ADMIN'],
    },
    {
      label: t('nav.mySchedule'),
      to: '/me/today',
      icon: CalendarCheck,
      roles: ['TEACHER', 'COORDINATOR', 'SCHOOL_ADMIN'],
    },
    {
      label: t('nav.timetable'),
      to: '/timetable',
      icon: CalendarDays,
      roles: ['SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER'],
    },
    {
      label: t('nav.substitutions'),
      to: '/substitutions',
      icon: UserCheck,
      roles: ['SCHOOL_ADMIN', 'COORDINATOR'],
    },
    {
      label: t('nav.subOverview'),
      to: '/substitutions/overview',
      icon: ClipboardList,
      roles: ['SCHOOL_ADMIN', 'COORDINATOR'],
    },
    {
      label: t('nav.subReports'),
      to: '/substitutions/reports',
      icon: BarChart3,
      roles: ['SCHOOL_ADMIN', 'COORDINATOR'],
    },
    {
      label: t('nav.generate'),
      to: '/generate',
      icon: Sparkles,
      roles: ['SCHOOL_ADMIN', 'COORDINATOR'],
    },
    {
      label: t('nav.versions'),
      to: '/versions',
      icon: GitBranch,
      roles: ['SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER'],
    },
    {
      label: t('nav.dashboard'),
      to: '/dashboard',
      icon: LayoutGrid,
      roles: ['SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER'],
    },
    {
      label: t('nav.timeGrid'),
      to: '/time-grid',
      icon: Clock,
      roles: ['SCHOOL_ADMIN', 'COORDINATOR'],
    },
    {
      label: t('nav.teachers'),
      to: '/teachers',
      icon: Users,
      roles: ['SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER'],
    },
    {
      label: t('nav.classes'),
      to: '/classes',
      icon: GraduationCap,
      roles: ['SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER'],
    },
    {
      label: t('nav.subjects'),
      to: '/subjects',
      icon: BookOpen,
      roles: ['SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER'],
    },
    {
      label: t('nav.rooms'),
      to: '/rooms',
      icon: DoorOpen,
      roles: ['SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER'],
    },
    {
      label: t('nav.lessons'),
      to: '/lessons',
      icon: Layers,
      roles: ['SCHOOL_ADMIN', 'COORDINATOR'],
    },
    {
      label: t('nav.academicYears'),
      to: '/academic-years',
      icon: Calendar,
      roles: ['SCHOOL_ADMIN', 'COORDINATOR'],
    },
  ];

  const filteredNavItems = navItems.filter((item) => hasRole(item.roles));

  return (
    <>
      {isOpen && (
        <div
          className="no-print fixed inset-0 z-40 bg-slate-900/40 backdrop-blur-xs lg:hidden"
          onClick={onClose}
        />
      )}

      <aside
        className={`no-print fixed inset-y-0 left-0 z-40 w-64 border-r border-slate-200 bg-white transition-transform duration-200 ease-in-out lg:static lg:translate-x-0 ${
          isOpen ? 'translate-x-0' : '-translate-x-full'
        }`}
      >
        <div className="flex h-16 items-center justify-between px-6 border-b border-slate-200 lg:hidden">
          <span className="font-bold text-slate-900 text-sm">{t('app.navigation')}</span>
          <button
            type="button"
            onClick={onClose}
            className="text-slate-400 hover:text-slate-600 p-1 rounded-lg"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="px-4 py-5">
          <div className="px-3 mb-2 text-[11px] font-bold uppercase tracking-wider text-slate-400">
            {isPlatformAdmin()
              ? t('nav.platformSection')
              : isZonalOfficer()
              ? t('nav.zonalSection')
              : t('nav.mainMenu')}
          </div>
          <nav className="space-y-1">
            {filteredNavItems.map((item) => {
              const Icon = item.icon;
              return (
                <NavLink
                  key={item.to}
                  to={item.to}
                  onClick={() => onClose()}
                  className={({ isActive }) =>
                    `flex items-center gap-3 px-3 py-2.5 rounded-xl text-sm font-semibold transition-all sinhala-tamil-safe ${
                      isActive
                        ? 'bg-indigo-50 text-indigo-700 shadow-xs shadow-indigo-100'
                        : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900'
                    }`
                  }
                >
                  <Icon className="w-4 h-4 shrink-0" />
                  <span className="truncate">{item.label}</span>
                </NavLink>
              );
            })}
          </nav>
        </div>

        <div className="absolute bottom-4 left-4 right-4 p-3 bg-slate-50 border border-slate-200 rounded-xl text-xs text-slate-500">
          <div className="font-bold text-slate-700 mb-0.5">{t('app.edition')}</div>
          <div>{t('app.mvpVersion')}</div>
        </div>
      </aside>
    </>
  );
};

export default Sidebar;
