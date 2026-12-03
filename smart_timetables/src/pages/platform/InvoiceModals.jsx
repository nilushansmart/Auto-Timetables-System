import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import platformService from '../../services/platformService';
import { getErrorMessage } from '../../api/client';
import { useToast } from '../../hooks/useToast';
import Modal from '../../components/common/Modal';
import Input from '../../components/common/Input';
import Select from '../../components/common/Select';
import Button from '../../components/common/Button';
import { formatCurrencyLkr } from './platformUtils';

const GenerateInvoiceForm = ({ onClose, fixedSchoolId, schools, plans, onSuccess }) => {
  const { t } = useTranslation();
  const toast = useToast();

  const [todayIso] = useState(() => new Date().toISOString().slice(0, 10));
  const [nextMonthIso] = useState(() => {
    const d = new Date();
    d.setMonth(d.getMonth() + 1);
    return d.toISOString().slice(0, 10);
  });
  const [dueIso] = useState(() => new Date(Date.now() + 14 * 86400000).toISOString().slice(0, 10));

  const [schoolId, setSchoolId] = useState(
    fixedSchoolId ? String(fixedSchoolId) : schools[0]?.id ? String(schools[0].id) : ''
  );
  const [planCode, setPlanCode] = useState(plans[1]?.code || plans[0]?.code || 'STANDARD');
  const [periodStart, setPeriodStart] = useState(todayIso);
  const [periodEnd, setPeriodEnd] = useState(nextMonthIso);
  const [dueDate, setDueDate] = useState(dueIso);
  const [amountLkr, setAmountLkr] = useState('');
  const [notes, setNotes] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!schoolId) return;
    setSubmitting(true);
    try {
      await platformService.generateInvoice(Number(schoolId), {
        periodStart,
        periodEnd,
        planCode: planCode || null,
        amountLkr: amountLkr ? Number(amountLkr) : null,
        dueDate: dueDate || null,
        notes: notes.trim() || null,
      });
      toast.success(t('platform.invoiceCreated'));
      onSuccess?.();
      onClose();
    } catch (err) {
      toast.error(getErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-4">
      {!fixedSchoolId && (
        <Select
          label={t('platform.selectSchool')}
          value={schoolId}
          onChange={(e) => setSchoolId(e.target.value)}
          options={schools.map((s) => ({ value: String(s.id), label: s.name }))}
          required
        />
      )}
      <Select
        label={t('platform.plan')}
        value={planCode}
        onChange={(e) => setPlanCode(e.target.value)}
        options={plans.map((p) => ({
          value: p.code,
          label: `${p.name} (${formatCurrencyLkr(p.priceLkr)})`,
        }))}
        required
      />
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Input
          label="Period Start"
          type="date"
          value={periodStart}
          onChange={(e) => setPeriodStart(e.target.value)}
          required
        />
        <Input
          label="Period End"
          type="date"
          value={periodEnd}
          onChange={(e) => setPeriodEnd(e.target.value)}
          required
        />
      </div>
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <Input
          label={t('platform.dueDate')}
          type="date"
          value={dueDate}
          onChange={(e) => setDueDate(e.target.value)}
        />
        <Input
          label={t('platform.amountLkr')}
          type="number"
          min="0"
          step="0.01"
          value={amountLkr}
          onChange={(e) => setAmountLkr(e.target.value)}
          placeholder="Plan default"
        />
      </div>
      <Input
        label="Notes"
        value={notes}
        onChange={(e) => setNotes(e.target.value)}
        placeholder="Optional billing note"
      />
      <div className="flex justify-end gap-2.5 pt-2 border-t border-slate-100">
        <Button variant="outline" onClick={onClose} disabled={submitting}>
          {t('common.cancel')}
        </Button>
        <Button type="submit" variant="primary" isLoading={submitting}>
          {t('platform.generateInvoice')}
        </Button>
      </div>
    </form>
  );
};

export const GenerateInvoiceModal = ({
  isOpen,
  onClose,
  schoolId: fixedSchoolId,
  schools = [],
  plans = [],
  onSuccess,
}) => {
  const { t } = useTranslation();
  return (
    <Modal isOpen={isOpen} onClose={onClose} title={t('platform.generateInvoice')}>
      {isOpen && (
        <GenerateInvoiceForm
          key={`${fixedSchoolId || 'all'}-${schools.length}-${plans.length}`}
          onClose={onClose}
          fixedSchoolId={fixedSchoolId}
          schools={schools}
          plans={plans}
          onSuccess={onSuccess}
        />
      )}
    </Modal>
  );
};

const MarkInvoicePaidForm = ({ invoice, onClose, onSuccess }) => {
  const { t } = useTranslation();
  const toast = useToast();

  const [providerReference, setProviderReference] = useState('');
  const [extendMonths, setExtendMonths] = useState('1');
  const [notes, setNotes] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!invoice) return;
    setSubmitting(true);
    try {
      await platformService.markInvoicePaid(invoice.id, {
        providerReference: providerReference.trim() || null,
        extendMonths: Number(extendMonths) || 1,
        notes: notes.trim() || null,
      });
      toast.success(t('platform.invoiceMarkedPaid'));
      onSuccess?.();
      onClose();
    } catch (err) {
      toast.error(getErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-4">
      <Input
        label={t('platform.providerRef')}
        value={providerReference}
        onChange={(e) => setProviderReference(e.target.value)}
        placeholder="e.g. BANK-SLIP-2026-001 (auto-generated if blank)"
      />
      <Input
        label={t('platform.extendMonths')}
        type="number"
        min={1}
        max={24}
        value={extendMonths}
        onChange={(e) => setExtendMonths(e.target.value)}
        required
      />
      <Input
        label="Notes"
        value={notes}
        onChange={(e) => setNotes(e.target.value)}
        placeholder="Verified manual settlement"
      />
      <div className="flex justify-end gap-2.5 pt-2 border-t border-slate-100">
        <Button variant="outline" onClick={onClose} disabled={submitting}>
          {t('common.cancel')}
        </Button>
        <Button type="submit" variant="primary" isLoading={submitting}>
          {t('platform.markPaid')}
        </Button>
      </div>
    </form>
  );
};

export const MarkInvoicePaidModal = ({ invoice, isOpen, onClose, onSuccess }) => {
  const { t } = useTranslation();
  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={t('platform.markPaid')}
      description={invoice ? `${invoice.invoiceNo} • ${formatCurrencyLkr(invoice.amountLkr)}` : ''}
    >
      {isOpen && invoice && (
        <MarkInvoicePaidForm
          key={invoice.id}
          invoice={invoice}
          onClose={onClose}
          onSuccess={onSuccess}
        />
      )}
    </Modal>
  );
};
