export const SCHOOL_TYPES = [
  'GOV_1AB',
  'GOV_1C',
  'GOV_TYPE2',
  'GOV_TYPE3',
  'PRIVATE',
  'INTERNATIONAL',
  'PIRIVENA',
];

export const SCHOOL_TYPE_LABELS = {
  GOV_1AB: 'Gov 1AB (All A/L)',
  GOV_1C: 'Gov 1C (Arts/Comm)',
  GOV_TYPE2: 'Gov Type 2 (Up to O/L)',
  GOV_TYPE3: 'Gov Type 3 (Primary)',
  PRIVATE: 'Private School',
  INTERNATIONAL: 'International School',
  PIRIVENA: 'Pirivena',
};

export const formatDateTime = (value, neverLabel = 'Never') => {
  if (!value) return neverLabel;
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return String(value);
  return date.toLocaleString(undefined, {
    year: 'numeric',
    month: 'short',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
};

export const formatDate = (value, fallback = '—') => {
  if (!value) return fallback;
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return String(value);
  return date.toLocaleDateString(undefined, {
    year: 'numeric',
    month: 'short',
    day: 'numeric',
  });
};

export const formatCurrencyLkr = (amount) => {
  const num = Number(amount ?? 0);
  if (num === 0) return 'LKR 0 (Free)';
  return `LKR ${num.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
};

export const getSchoolLifecycleStatus = (school) => {
  if (school?.deletedAt) return 'PENDING_DELETION';
  if (school?.active) return 'ACTIVE';
  return 'INACTIVE';
};

export const getSchoolStatusBadgeVariant = (status) => {
  switch (status) {
    case 'ACTIVE':
      return 'emerald';
    case 'PENDING_DELETION':
      return 'rose';
    default:
      return 'amber';
  }
};

export const getSubscriptionBadgeVariant = (status) => {
  switch (status) {
    case 'ACTIVE':
      return 'emerald';
    case 'TRIAL':
      return 'indigo';
    case 'EXPIRED':
      return 'rose';
    default:
      return 'slate';
  }
};

export const getInvoiceBadgeVariant = (status) => {
  switch (status) {
    case 'PAID':
      return 'emerald';
    case 'PENDING':
      return 'amber';
    case 'FAILED':
      return 'rose';
    default:
      return 'slate';
  }
};

export const triggerBlobDownload = (blob, filename) => {
  const url = window.URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.URL.revokeObjectURL(url);
};
