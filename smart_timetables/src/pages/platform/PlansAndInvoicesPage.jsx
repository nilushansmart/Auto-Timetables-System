import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { motion } from 'motion/react';
import { CreditCard, Receipt, CheckCircle2, RefreshCw } from 'lucide-react';
import platformService from '../../services/platformService';
import { getErrorMessage } from '../../api/client';
import { pageVariants } from '../../motion';
import PageHeader from '../../components/layout/PageHeader';
import Button from '../../components/common/Button';
import Badge from '../../components/common/Badge';
import Select from '../../components/common/Select';
import EmptyState from '../../components/common/EmptyState';
import ErrorAlert from '../../components/feedback/ErrorAlert';
import { CardGridSkeleton, TableSkeleton } from '../../components/common/Skeleton';
import Table, {
  TableHeader,
  TableBody,
  TableRow,
  TableHead,
  TableCell,
} from '../../components/common/Table';
import { GenerateInvoiceModal, MarkInvoicePaidModal } from './InvoiceModals';
import { formatCurrencyLkr, formatDate, getInvoiceBadgeVariant } from './platformUtils';

export const PlansAndInvoicesPage = () => {
  const { t } = useTranslation();

  const [plans, setPlans] = useState([]);
  const [schools, setSchools] = useState([]);
  const [invoices, setInvoices] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [schoolFilter, setSchoolFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [genOpen, setGenOpen] = useState(false);
  const [markPaidTarget, setMarkPaidTarget] = useState(null);

  const loadData = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [planRes, schoolRes, invoiceRes] = await Promise.all([
        platformService.listPlans(),
        platformService.listSchools({ page: 0, size: 200, includeDeleted: true }),
        platformService.listAllInvoices({
          page: 0,
          size: 100,
          schoolId: schoolFilter || undefined,
          status: statusFilter || undefined,
        }),
      ]);
      setPlans(planRes || []);
      setSchools(schoolRes?.content || []);
      setInvoices(invoiceRes?.content || []);
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [schoolFilter, statusFilter]);

  useEffect(() => {
    let active = true;
    Promise.all([
      platformService.listPlans(),
      platformService.listSchools({ page: 0, size: 200, includeDeleted: true }),
      platformService.listAllInvoices({
        page: 0,
        size: 100,
        schoolId: schoolFilter || undefined,
        status: statusFilter || undefined,
      }),
    ])
      .then(([planRes, schoolRes, invoiceRes]) => {
        if (!active) return;
        setPlans(planRes || []);
        setSchools(schoolRes?.content || []);
        setInvoices(invoiceRes?.content || []);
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
  }, [schoolFilter, statusFilter]);

  const schoolNameById = useMemo(
    () => Object.fromEntries(schools.map((s) => [s.id, s.name])),
    [schools]
  );

  return (
    <motion.div variants={pageVariants} initial="initial" animate="animate" className="space-y-6 sinhala-tamil-safe">
      <PageHeader title={t('platform.plansTitle')} subtitle={t('platform.plansSubtitle')}>
        <Button variant="outline" size="md" onClick={loadData} disabled={loading}>
          <RefreshCw className="w-4 h-4 mr-1.5" />
          {t('common.refresh')}
        </Button>
        <Button
          variant="primary"
          size="md"
          onClick={() => setGenOpen(true)}
          disabled={schools.length === 0}
        >
          <Receipt className="w-4 h-4 mr-1.5" />
          {t('platform.generateInvoice')}
        </Button>
      </PageHeader>

      {error && <ErrorAlert message={error} onRetry={loadData} />}

      {/* Plan Catalog */}
      {loading ? (
        <CardGridSkeleton cards={3} />
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
          {plans.map((plan) => (
            <div key={plan.code} className="bg-white rounded-2xl border border-slate-200 p-5 shadow-xs space-y-2.5">
              <div className="flex items-center justify-between gap-2">
                <div className="flex items-center gap-2 font-bold text-slate-900">
                  <CreditCard className="w-4 h-4 text-indigo-600" />
                  <span>{plan.name}</span>
                </div>
                <Badge variant="indigo" size="sm">{plan.billingCycle}</Badge>
              </div>
              <div className="text-xl font-black text-indigo-700">
                {formatCurrencyLkr(plan.priceLkr)}
              </div>
              <p className="text-xs text-slate-600">{plan.description}</p>
              <div className="pt-2 border-t border-slate-100 text-xs text-slate-500 flex items-center justify-between">
                <span>Max {t('platform.teachers')}: <strong>{plan.maxTeachers}</strong></span>
                <span>Max {t('platform.classes')}: <strong>{plan.maxClasses}</strong></span>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Invoice Filters */}
      <div className="bg-white rounded-2xl border border-slate-200 p-4 shadow-xs grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Select
          label={t('platform.selectSchool')}
          value={schoolFilter}
          onChange={(e) => setSchoolFilter(e.target.value)}
          options={[
            { value: '', label: t('common.all') },
            ...schools.map((s) => ({ value: String(s.id), label: s.name })),
          ]}
          placeholder={null}
        />
        <Select
          label={t('common.status')}
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
          options={[
            { value: '', label: t('common.all') },
            { value: 'PENDING', label: 'PENDING' },
            { value: 'PAID', label: 'PAID' },
            { value: 'VOID', label: 'VOID' },
            { value: 'FAILED', label: 'FAILED' },
          ]}
          placeholder={null}
        />
      </div>

      {loading ? (
        <TableSkeleton rows={5} columns={6} />
      ) : invoices.length === 0 ? (
        <EmptyState
          icon={Receipt}
          title="No invoices found"
          description="Try clearing your filters or generate a new invoice for a school."
        />
      ) : (
        <Table>
          <TableHeader>
            <tr>
              <TableHead>{t('platform.invoiceNo')}</TableHead>
              <TableHead>{t('platform.schoolName')}</TableHead>
              <TableHead>{t('platform.periodRange')}</TableHead>
              <TableHead>{t('platform.amountLkr')}</TableHead>
              <TableHead>{t('common.status')}</TableHead>
              <TableHead>{t('platform.dueDate')}</TableHead>
              <TableHead className="text-right">{t('common.actions')}</TableHead>
            </tr>
          </TableHeader>
          <TableBody>
            {invoices.map((inv) => (
              <TableRow key={inv.id}>
                <TableCell className="font-mono text-xs font-bold text-slate-900">{inv.invoiceNo}</TableCell>
                <TableCell>
                  <Link
                    to={`/platform/schools/${inv.schoolId}`}
                    className="font-semibold text-indigo-600 hover:underline text-xs"
                  >
                    {schoolNameById[inv.schoolId] || `School #${inv.schoolId}`}
                  </Link>
                </TableCell>
                <TableCell className="text-xs text-slate-600">
                  {formatDate(inv.periodStart)} – {formatDate(inv.periodEnd)}
                </TableCell>
                <TableCell className="font-semibold text-slate-900">{formatCurrencyLkr(inv.amountLkr)}</TableCell>
                <TableCell>
                  <Badge variant={getInvoiceBadgeVariant(inv.status)} size="sm">{inv.status}</Badge>
                </TableCell>
                <TableCell className="text-xs text-slate-500">{formatDate(inv.dueDate)}</TableCell>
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

      <GenerateInvoiceModal
        isOpen={genOpen}
        onClose={() => setGenOpen(false)}
        schools={schools.filter((s) => !s.deletedAt)}
        plans={plans}
        onSuccess={loadData}
      />

      <MarkInvoicePaidModal
        invoice={markPaidTarget}
        isOpen={Boolean(markPaidTarget)}
        onClose={() => setMarkPaidTarget(null)}
        onSuccess={loadData}
      />
    </motion.div>
  );
};

export default PlansAndInvoicesPage;
