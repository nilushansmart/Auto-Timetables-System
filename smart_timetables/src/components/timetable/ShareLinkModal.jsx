import { useState, useEffect } from 'react';
import { useTranslation } from 'react-i18next';
import { Link2, Copy, ExternalLink, Trash2, AlertCircle } from 'lucide-react';
import Modal from '../common/Modal';
import Button from '../common/Button';
import Spinner from '../common/Spinner';
import { useToast } from '../../hooks/useToast';
import { getErrorMessage } from '../../api/client';
import exportService from '../../services/exportService';

export const ShareLinkModal = ({ isOpen, onClose, version }) => {
  const { t } = useTranslation();
  const toast = useToast();

  const [shareData, setShareData] = useState(null);
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);

  const isPublished = version?.status === 'PUBLISHED';

  useEffect(() => {
    if (!isOpen || !version?.id || !isPublished) return;
    let cancelled = false;
    Promise.resolve().then(() => {
      if (!cancelled) setLoading(true);
    });
    exportService
      .getActiveShareLink(version.id)
      .then((res) => {
        if (!cancelled) setShareData(res || null);
      })
      .catch(() => {
        if (!cancelled) setShareData(null);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [isOpen, version?.id, isPublished]);

  const fullUrl = shareData?.token
    ? `${window.location.origin}/share/${shareData.token}`
    : '';

  const handleGenerate = async () => {
    if (!version?.id) return;
    setBusy(true);
    try {
      const res = await exportService.createOrGetShareLink(version.id);
      setShareData(res);
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to generate share link'));
    } finally {
      setBusy(false);
    }
  };

  const handleRevoke = async () => {
    if (!version?.id) return;
    setBusy(true);
    try {
      await exportService.revokeShareLink(version.id);
      setShareData(null);
      toast.info(t('share.revokeSuccess'));
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to revoke share link'));
    } finally {
      setBusy(false);
    }
  };

  const handleCopy = async () => {
    if (!fullUrl) return;
    try {
      await navigator.clipboard.writeText(fullUrl);
      toast.success(t('share.copied'));
    } catch {
      toast.info(fullUrl);
    }
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={t('share.modalTitle')}
      description={t('share.modalDesc')}
      maxWidth="max-w-lg"
    >
      {!isPublished ? (
        <div className="flex items-start gap-3 rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-950">
          <AlertCircle className="w-5 h-5 text-amber-600 shrink-0 mt-0.5" aria-hidden="true" />
          <p>{t('share.onlyPublished')}</p>
        </div>
      ) : loading ? (
        <div className="flex justify-center py-8">
          <Spinner />
        </div>
      ) : shareData?.token ? (
        <div className="space-y-4">
          <div className="space-y-1.5">
            <label htmlFor="public-share-url" className="block text-xs font-bold text-slate-700">
              {t('share.activeLink')}
            </label>
            <div className="flex items-center gap-2">
              <input
                id="public-share-url"
                type="text"
                readOnly
                value={fullUrl}
                className="flex-1 px-3 py-2 text-xs font-mono bg-slate-50 border border-slate-200 rounded-xl text-slate-800"
              />
              <Button variant="outline" size="sm" icon={Copy} onClick={handleCopy}>
                {t('share.copyLink')}
              </Button>
            </div>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-2 pt-3 border-t border-slate-100">
            <Button
              variant="danger"
              size="sm"
              icon={Trash2}
              onClick={handleRevoke}
              isLoading={busy}
            >
              {t('share.revokeLink')}
            </Button>

            <a
              href={fullUrl}
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-indigo-600 text-white text-xs font-semibold hover:bg-indigo-700"
            >
              <ExternalLink className="w-3.5 h-3.5" aria-hidden="true" />
              <span>{t('share.openLink')}</span>
            </a>
          </div>
        </div>
      ) : (
        <div className="space-y-4">
          <p className="text-sm text-slate-600">{t('share.noActiveLink')}</p>
          <div className="flex justify-end gap-2 pt-3 border-t border-slate-100">
            <Button variant="outline" onClick={onClose}>
              {t('common.close')}
            </Button>
            <Button variant="primary" icon={Link2} onClick={handleGenerate} isLoading={busy}>
              {t('share.generateLink')}
            </Button>
          </div>
        </div>
      )}
    </Modal>
  );
};

export default ShareLinkModal;
