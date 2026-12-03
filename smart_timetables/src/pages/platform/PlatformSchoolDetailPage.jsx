import { useCallback, useEffect, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { motion } from 'motion/react';
import {
  ArrowLeft,
  Users,
  GraduationCap,
  Clock,
  CalendarCheck,
  Edit3,
  CreditCard,
  Receipt,
  ShieldAlert,
  History,
  DatabaseBackup,
  CheckCircle2,
} from 'lucide-react';
import platformService from '../../services/platformService';
import { getErrorMessage } from '../../api/client';
import { useToast } from '../../hooks/useToast';
import { pageVariants } from '../../motion';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Badge from '../../components/common/Badge';
import Modal from '../../components/common/Modal';
import Input from '../../components/common/Input';
import Select from '../../components/common/Select';
import EmptyState from '../../components/common/EmptyState';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import { DetailSkeleton } from '../../components/common/Skeleton';
import Table, {
  TableHeader,
  TableBody,
  TableRow,
  TableHead,
  TableCell,
} from '../../components/common/Table';
import { GenerateInvoiceModal, MarkInvoicePaidModal } from './InvoiceModals';
import {
  SCHOOL_TYPES,
  SCHOOL_TYPE_LABELS,
  formatCurrencyLkr,
  formatDate,
  formatDateTime,
  getInvoiceBadgeVariant,
  getSchoolLifecycleStatus,
  getSchoolStatusBadgeVariant,
  getSubscriptionBadgeVariant,
} from './platformUtils';

export const PlatformSchoolDetailPage = () => {
  const { schoolId } = useParams();
  const { t } = useTranslation();
  const toast = useToast();
  const navigate = useNavigate();

  const [school, setSchool] = useState(null);
  const [plans, setPlans] = useState([]);
  const [invoices, setInvoices] = useState([]);
  const [usersSummary, setUsersSummary] = useState([]);
  const [auditLogs, setAuditLogs] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [editOpen, setEditOpen] = useState(false);
  const [editForm, setEditForm] = useState({
    name: '',
    censusNo: '',
    type: 'GOV_1AB',
    province: '',
    zone: '',
    district: '',
    timezone: 'Asia/Colombo',
  });
  const [savingEdit, setSavingEdit] = useState(false);

  const [planOpen, setPlanOpen] = useState(false);
  const [planForm, setPlanForm] = useState({ planCode: 'STANDARD', status: 'ACTIVE' });
  const [savingPlan, setSavingPlan] = useState(false);

  const [invoiceModalOpen, setInvoiceModalOpen] = useState(false);
  const [markPaidTarget, setMarkPaidTarget] = useState(null);

  const applyLoadedDetail = (schoolRes, plansRes, invoicesRes, usersRes, auditRes) => {
    setSchool(schoolRes);
    setPlans(plansRes || []);
    setInvoices(invoicesRes?.content || []);
    setUsersSummary(usersRes || []);
    setAuditLogs(auditRes?.content || []);

    setEditForm({
      name: schoolRes.name || '',
      censusNo: schoolRes.censusNo || '',
      type: schoolRes.type || 'GOV_1AB',
      province: schoolRes.province || '',
      zone: schoolRes.zone || '',
      district: schoolRes.district || '',
      timezone: schoolRes.timezone || 'Asia/Colombo',
    });
    if (schoolRes.subscription) {
      setPlanForm({
        planCode: schoolRes.subscription.planCode || 'STANDARD',
        status: schoolRes.subscription.status || 'ACTIVE',
      });
    }
  };

  const loadDetail = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [schoolRes, plansRes, invoicesRes, usersRes, auditRes] = await Promise.all([
        platformService.getSchool(schoolId),
        platformService.listPlans(),
        platformService.listSchoolInvoices(schoolId, { page: 0, size: 50 }),
        platformService.listSchoolUsers(schoolId),
        platformService.listAuditLogs({ schoolId, page: 0, size: 50 }),
      ]);
      applyLoadedDetail(schoolRes, plansRes, invoicesRes, usersRes, auditRes);
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [schoolId]);

  useEffect(() => {
    let active = true;
    Promise.all([
      platformService.getSchool(schoolId),
      platformService.listPlans(),
      platformService.listSchoolInvoices(schoolId, { page: 0, size: 50 }),
      platformService.listSchoolUsers(schoolId),
      platformService.listAuditLogs({ schoolId, page: 0, size: 50 }),
    ])
      .then(([schoolRes, plansRes, invoicesRes, usersRes, auditRes]) => {
        if (!active) return;
        applyLoadedDetail(schoolRes, plansRes, invoicesRes, usersRes, auditRes);
        setError('');
      })
      .catch((err) => {
        if (active) setError(getErrorMessage(err));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [schoolId]);

  const handleSaveEdit = async (e) => {
    e.preventDefault();
    setSavingEdit(true);
    try {
      await platformService.updateSchool(schoolId, {
        ...editForm,
        censusNo: editForm.censusNo.trim() || null,
        province: editForm.province.trim() || null,
        zone: editForm.zone.trim() || null,
        district: editForm.district.trim() || null,
      });
      toast.success(t('common.save'));
      setEditOpen(false);
      await loadDetail();
    } catch (err) {
      toast.error(getErrorMessage(err));
    } finally {
      setSavingEdit(false);
    }
  };

  const handleSavePlan = async (e) => {
    e.preventDefault();
    setSavingPlan(true);
    try {
      await platformService.assignSubscription(schoolId, {
        planCode: planForm.planCode,
        status: planForm.status,
      });
      toast.success(t('platform.subscriptionUpdated'));
      setPlanOpen(false);
      await loadDetail();
    } catch (err) {
      toast.error(getErrorMessage(err));
    } finally {
      setSavingPlan(false);
    }
  };

  if (loading) {
    return <DetailSkeleton />;
  }

  if (error) {
    return <ErrorAlert message={error} onRetry={loadDetail} />;
  }

  if (!school) return null;

  const lifecycle = getSchoolLifecycleStatus(school);
  const subStatus = school.subscription?.expired ? 'EXPIRED' : school.subscription?.status;

  return (
    <motion.div variants={pageVariants} initial="initial" animate="animate" className="space-y-6 sinhala-tamil-safe">
      <PageHeader
        title={school.name}
        subtitle={`${SCHOOL_TYPE_LABELS[school.type] || school.type} • ${school.censusNo || `#${school.id}`} • ${[school.zone, school.district, school.province].filter(Boolean).join(', ') || '—'}`}
        badge={
          <Badge variant={getSchoolStatusBadgeVariant(lifecycle)}>
            {lifecycle === 'ACTIVE'
              ? t('platform.statusActive')
              : lifecycle === 'PENDING_DELETION'
                ? t('platform.statusPendingDeletion')
                : t('platform.statusInactive')}
          </Badge>
        }
      >
        <Button variant="outline" size="md" onClick={() => navigate('/platform/schools')}>
          <ArrowLeft className="w-4 h-4 mr-1.5" />
          {t('nav.platformSchools')}
        </Button>
        {!school.deletedAt && (
          <Button variant="outline" size="md" onClick={() => setEditOpen(true)}>
            <Edit3 className="w-4 h-4 mr-1.5" />
            {t('platform.editSchool')}
          </Button>
        )}
        <Button variant="secondary" size="md" onClick={() => navigate(`/platform/data-tools?schoolId=${school.id}`)}>
          <DatabaseBackup className="w-4 h-4 mr-1.5" />
          {t('nav.platformDataTools')}
        </Button>
      </PageHeader>

      {school.deletedAt && (
        <div className="rounded-2xl border border-rose-200 bg-rose-50 p-4 flex items-start gap-3 text-sm text-rose-800">
          <ShieldAlert className="w-5 h-5 text-rose-600 shrink-0 mt-0.5" />
          <div>
            <div className="font-bold">{t('platform.statusPendingDeletion')}</div>
            <div className="text-xs mt-0.5">
              Purge scheduled after {formatDateTime(school.purgeAfter)}
            </div>
          </div>
        </div>
      )}

      {/* Usage KPI Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        {[
          { icon: Users, color: 'bg-indigo-50 text-indigo-600', label: t('platform.teachers'), val: school.teacherCount ?? 0 },
          { icon: GraduationCap, color: 'bg-emerald-50 text-emerald-600', label: t('platform.classes'), val: school.classCount ?? 0 },
          { icon: Clock, color: 'bg-sky-50 text-sky-600', label: t('platform.lastLogin'), val: formatDateTime(school.lastLoginAt, t('platform.never')) },
          { icon: CalendarCheck, color: 'bg-purple-50 text-purple-600', label: t('platform.lastGenerated'), val: formatDateTime(school.lastTimetableGeneratedAt, t('platform.never')) },
        ].map((kpi) => {
          const Icon = kpi.icon;
          return (
            <div key={kpi.label} className="bg-white rounded-2xl border border-slate-200 p-4 flex items-center gap-3.5 shadow-xs">
              <div className={`w-10 h-10 rounded-xl flex items-center justify-center shrink-0 ${kpi.color}`}>
                <Icon className="w-5 h-5" />
              </div>
              <div className="min-w-0">
                <div className="text-xs font-semibold text-slate-400 uppercase">{kpi.label}</div>
                <div className="text-sm font-bold text-slate-900 truncate mt-0.5">{kpi.val}</div>
              </div>
            </div>
          );
        })}
      </div>

      {/* Subscription Panel */}
      <div className="bg-white rounded-2xl border border-slate-200 p-6 shadow-xs">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-start gap-3">
            <div className="w-10 h-10 rounded-xl bg-indigo-50 text-indigo-600 flex items-center justify-center shrink-0">
              <CreditCard className="w-5 h-5" />
            </div>
            <div>
              <h2 className="text-base font-bold text-slate-900">{t('platform.stepPlan')}</h2>
              {school.subscription ? (
                <div className="text-sm text-slate-600 mt-1 flex flex-wrap items-center gap-2">
                  <span className="font-semibold text-slate-900">{school.subscription.planName}</span>
                  <Badge variant={getSubscriptionBadgeVariant(subStatus)} size="sm">
                    {subStatus}
                  </Badge>
                  <span className="text-xs text-slate-500">
                    {t('platform.expires')}: {formatDate(school.subscription.expiresAt)}
                  </span>
                </div>
              ) : (
                <p className="text-xs text-slate-500 mt-1">No subscription assigned</p>
              )}
            </div>
          </div>

          <div className="flex items-center gap-2.5">
            <Button variant="outline" size="sm" onClick={() => setPlanOpen(true)}>
              {t('platform.changePlan')}
            </Button>
            <Button variant="primary" size="sm" onClick={() => setInvoiceModalOpen(true)}>
              <Receipt className="w-3.5 h-3.5 mr-1.5" />
              {t('platform.generateInvoice')}
            </Button>
          </div>
        </div>
      </div>

      {/* Invoices */}
      <div className="space-y-3">
        <h2 className="text-base font-bold text-slate-900">{t('platform.plansTitle')}</h2>
        {invoices.length === 0 ? (
          <EmptyState
            icon={Receipt}
            title="No invoices generated yet"
            description="Generate a billing period invoice or mark an existing invoice as paid."
          />
        ) : (
          <Table>
            <TableHeader>
              <tr>
                <TableHead>{t('platform.invoiceNo')}</TableHead>
                <TableHead>{t('platform.periodRange')}</TableHead>
                <TableHead>{t('platform.amountLkr')}</TableHead>
                <TableHead>{t('common.status')}</TableHead>
                <TableHead>{t('platform.providerRef')}</TableHead>
                <TableHead className="text-right">{t('common.actions')}</TableHead>
              </tr>
            </TableHeader>
            <TableBody>
              {invoices.map((inv) => (
                <TableRow key={inv.id}>
                  <TableCell className="font-mono text-xs font-bold text-slate-900">{inv.invoiceNo}</TableCell>
                  <TableCell className="text-xs text-slate-600">
                    {formatDate(inv.periodStart)} – {formatDate(inv.periodEnd)}
                  </TableCell>
                  <TableCell className="font-semibold text-slate-900">{formatCurrencyLkr(inv.amountLkr)}</TableCell>
                  <TableCell>
                    <Badge variant={getInvoiceBadgeVariant(inv.status)} size="sm">
                      {inv.status}
                    </Badge>
                  </TableCell>
                  <TableCell className="text-xs text-slate-500">{inv.providerReference || inv.provider}</TableCell>
                  <TableCell className="text-right">
                    {inv.status === 'PENDING' && (
                      <Button variant="secondary" size="sm" onClick={() => setMarkPaidTarget(inv)}>
                        <CheckCircle2 className="w-3.5 h-3.5 mr-1 text-emerald-600" />
                        {t('platform.markPaid')}
                      </Button>
                    )}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </div>

      {/* Users Access Summary (Non-PII) + Audit Trail */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <div className="space-y-3">
          <div>
            <h2 className="text-base font-bold text-slate-900">{t('platform.usersSectionTitle')}</h2>
            <p className="text-xs text-slate-500">{t('platform.usersSectionDesc')}</p>
          </div>
          {usersSummary.length === 0 ? (
            <EmptyState icon={Users} title="No users" description="No user accounts exist for this school." />
          ) : (
            <Table>
              <TableHeader>
                <tr>
                  <TableHead>ID</TableHead>
                  <TableHead>Role</TableHead>
                  <TableHead>{t('common.status')}</TableHead>
                  <TableHead>{t('platform.lastLogin')}</TableHead>
                </tr>
              </TableHeader>
              <TableBody>
                {usersSummary.map((u) => (
                  <TableRow key={u.userId}>
                    <TableCell className="font-mono text-xs">#{u.userId}</TableCell>
                    <TableCell>
                      <Badge variant="indigo" size="sm">{u.role}</Badge>
                    </TableCell>
                    <TableCell>
                      <Badge variant={u.pendingPasswordSetup ? 'amber' : 'emerald'} size="sm">
                        {u.pendingPasswordSetup ? t('platform.pendingSetupBadge') : t('platform.setupCompletedBadge')}
                      </Badge>
                    </TableCell>
                    <TableCell className="text-xs text-slate-500">
                      {formatDateTime(u.lastLoginAt, t('platform.never'))}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          )}
        </div>

        <div className="space-y-3">
          <h2 className="text-base font-bold text-slate-900">{t('platform.auditLogTitle')}</h2>
          {auditLogs.length === 0 ? (
            <EmptyState icon={History} title="No audit events yet" description="Lifecycle and billing actions appear here." />
          ) : (
            <Table>
              <TableHeader>
                <tr>
                  <TableHead>Action</TableHead>
                  <TableHead>Entity</TableHead>
                  <TableHead>Time</TableHead>
                </tr>
              </TableHeader>
              <TableBody>
                {auditLogs.map((log) => (
                  <TableRow key={log.id}>
                    <TableCell>
                      <Badge variant="slate" size="sm">{log.action}</Badge>
                    </TableCell>
                    <TableCell className="text-xs text-slate-600">{log.entity || '—'}</TableCell>
                    <TableCell className="text-xs text-slate-500">{formatDateTime(log.createdAt)}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          )}
        </div>
      </div>

      {/* Edit Metadata Modal */}
      <Modal isOpen={editOpen} onClose={() => !savingEdit && setEditOpen(false)} title={t('platform.editSchool')}>
        <form onSubmit={handleSaveEdit} className="space-y-4">
          <Input
            label={t('platform.schoolName')}
            value={editForm.name}
            onChange={(e) => setEditForm((f) => ({ ...f, name: e.target.value }))}
            required
          />
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Input
              label={t('platform.censusNo')}
              value={editForm.censusNo}
              onChange={(e) => setEditForm((f) => ({ ...f, censusNo: e.target.value }))}
            />
            <Select
              label={t('platform.schoolType')}
              value={editForm.type}
              onChange={(e) => setEditForm((f) => ({ ...f, type: e.target.value }))}
              options={SCHOOL_TYPES.map((st) => ({ value: st, label: SCHOOL_TYPE_LABELS[st] || st }))}
              required
            />
            <Input
              label={t('platform.province')}
              value={editForm.province}
              onChange={(e) => setEditForm((f) => ({ ...f, province: e.target.value }))}
            />
            <Input
              label={t('platform.zone')}
              value={editForm.zone}
              onChange={(e) => setEditForm((f) => ({ ...f, zone: e.target.value }))}
            />
            <Input
              label={t('platform.district')}
              value={editForm.district}
              onChange={(e) => setEditForm((f) => ({ ...f, district: e.target.value }))}
            />
            <Input
              label={t('platform.timezone')}
              value={editForm.timezone}
              onChange={(e) => setEditForm((f) => ({ ...f, timezone: e.target.value }))}
            />
          </div>
          <div className="flex justify-end gap-2.5 pt-2 border-t border-slate-100">
            <Button variant="outline" onClick={() => setEditOpen(false)} disabled={savingEdit}>
              {t('common.cancel')}
            </Button>
            <Button type="submit" variant="primary" isLoading={savingEdit}>
              {t('common.save')}
            </Button>
          </div>
        </form>
      </Modal>

      {/* Change Subscription Plan Modal */}
      <Modal isOpen={planOpen} onClose={() => !savingPlan && setPlanOpen(false)} title={t('platform.changePlan')}>
        <form onSubmit={handleSavePlan} className="space-y-4">
          <Select
            label={t('platform.plan')}
            value={planForm.planCode}
            onChange={(e) => setPlanForm((f) => ({ ...f, planCode: e.target.value }))}
            options={plans.map((p) => ({
              value: p.code,
              label: `${p.name} (${formatCurrencyLkr(p.priceLkr)})`,
            }))}
            required
          />
          <Select
            label={t('common.status')}
            value={planForm.status}
            onChange={(e) => setPlanForm((f) => ({ ...f, status: e.target.value }))}
            options={[
              { value: 'TRIAL', label: 'TRIAL' },
              { value: 'ACTIVE', label: 'ACTIVE' },
              { value: 'EXPIRED', label: 'EXPIRED' },
              { value: 'CANCELLED', label: 'CANCELLED' },
            ]}
            required
          />
          <div className="flex justify-end gap-2.5 pt-2 border-t border-slate-100">
            <Button variant="outline" onClick={() => setPlanOpen(false)} disabled={savingPlan}>
              {t('common.cancel')}
            </Button>
            <Button type="submit" variant="primary" isLoading={savingPlan}>
              {t('common.save')}
            </Button>
          </div>
        </form>
      </Modal>

      <GenerateInvoiceModal
        isOpen={invoiceModalOpen}
        onClose={() => setInvoiceModalOpen(false)}
        schoolId={school.id}
        plans={plans}
        onSuccess={loadDetail}
      />

      <MarkInvoicePaidModal
        invoice={markPaidTarget}
        isOpen={Boolean(markPaidTarget)}
        onClose={() => setMarkPaidTarget(null)}
        onSuccess={loadDetail}
      />
    </motion.div>
  );
};

export default PlatformSchoolDetailPage;
