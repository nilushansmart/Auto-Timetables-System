import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Download, Upload, FileSpreadsheet, AlertTriangle, CheckCircle2 } from 'lucide-react';
import Modal from '../common/Modal';
import Button from '../common/Button';
import { useToast } from '../../hooks/useToast';
import { getErrorMessage } from '../../api/client';
import exportService from '../../services/exportService';

export const ExcelImportModal = ({ isOpen, onClose, onImportComplete }) => {
  const { t } = useTranslation();
  const toast = useToast();

  const [selectedFile, setSelectedFile] = useState(null);
  const [busyAction, setBusyAction] = useState('');
  const [validationResult, setValidationResult] = useState(null);

  const handleDownloadTemplate = async () => {
    setBusyAction('template');
    try {
      await exportService.downloadExcelTemplate();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to download template'));
    } finally {
      setBusyAction('');
    }
  };

  const handleExportMaster = async () => {
    setBusyAction('export');
    try {
      await exportService.exportMasterExcel();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to export master data'));
    } finally {
      setBusyAction('');
    }
  };

  const handleImport = async (e) => {
    e.preventDefault();
    if (!selectedFile) return;

    setBusyAction('import');
    setValidationResult(null);
    try {
      const result = await exportService.importMasterExcel(selectedFile);
      setValidationResult(result);
      if (result.valid) {
        toast.success(
          t('excel.importSuccess', {
            subjects: result.subjectsImported,
            teachers: result.teachersImported,
            rooms: result.roomsImported,
            classes: result.classesImported,
            lessons: result.lessonsImported,
          })
        );
        onImportComplete?.();
      } else {
        toast.error(t('excel.validationFailed', { count: result.errors?.length || 0 }));
      }
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to import Excel workbook'));
    } finally {
      setBusyAction('');
    }
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={t('excel.modalTitle')}
      description={t('excel.modalDesc')}
      maxWidth="max-w-3xl"
    >
      <div className="space-y-5">
        <div className="flex flex-wrap gap-2.5">
          <Button
            variant="outline"
            icon={Download}
            onClick={handleDownloadTemplate}
            isLoading={busyAction === 'template'}
          >
            {t('excel.downloadTemplate')}
          </Button>
          <Button
            variant="secondary"
            icon={FileSpreadsheet}
            onClick={handleExportMaster}
            isLoading={busyAction === 'export'}
          >
            {t('excel.exportData')}
          </Button>
        </div>

        <form onSubmit={handleImport} className="space-y-4 rounded-2xl border border-slate-200 bg-slate-50/70 p-4">
          <div>
            <label htmlFor="excel-file-input" className="block text-sm font-semibold text-slate-800 mb-1.5">
              {t('excel.uploadLabel')}
            </label>
            <input
              id="excel-file-input"
              type="file"
              accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
              onChange={(e) => {
                setSelectedFile(e.target.files?.[0] || null);
                setValidationResult(null);
              }}
              className="block w-full text-sm text-slate-600 file:mr-3 file:py-2 file:px-4 file:rounded-xl file:border-0 file:text-xs file:font-bold file:bg-indigo-50 file:text-indigo-700 hover:file:bg-indigo-100 cursor-pointer"
            />
            <p className="text-xs text-slate-500 mt-1.5">{t('excel.atomicNote')}</p>
          </div>

          <div className="flex justify-end">
            <Button
              type="submit"
              variant="primary"
              icon={Upload}
              disabled={!selectedFile}
              isLoading={busyAction === 'import'}
            >
              {t('excel.importBtn')}
            </Button>
          </div>
        </form>

        {validationResult && !validationResult.valid && (
          <div className="space-y-2.5">
            <div className="flex items-center gap-2 text-sm font-bold text-rose-700">
              <AlertTriangle className="w-4 h-4 shrink-0" aria-hidden="true" />
              <span>{t('excel.validationFailed', { count: validationResult.errors?.length || 0 })}</span>
            </div>
            <div tabIndex={0} role="region" aria-label="Import validation errors" className="overflow-x-auto rounded-xl border border-rose-200 bg-white max-h-64">
              <table className="w-full text-left border-collapse text-xs">
                <thead>
                  <tr className="bg-rose-50 border-b border-rose-200 text-rose-900 uppercase">
                    <th scope="col" className="px-3 py-2">{t('excel.sheet')}</th>
                    <th scope="col" className="px-3 py-2">{t('excel.row')}</th>
                    <th scope="col" className="px-3 py-2">{t('excel.field')}</th>
                    <th scope="col" className="px-3 py-2">{t('excel.value')}</th>
                    <th scope="col" className="px-3 py-2">{t('excel.issue')}</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-rose-100">
                  {validationResult.errors.map((err, idx) => (
                    <tr key={idx}>
                      <td className="px-3 py-2 font-bold text-slate-900">{err.sheet}</td>
                      <td className="px-3 py-2 font-mono">{err.rowNumber}</td>
                      <td className="px-3 py-2 font-mono text-rose-700">{err.field}</td>
                      <td className="px-3 py-2 text-slate-600">{err.value || '—'}</td>
                      <td className="px-3 py-2 text-slate-800">{err.message}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {validationResult?.valid && (
          <div className="flex items-center gap-2.5 rounded-xl border border-emerald-200 bg-emerald-50 p-3.5 text-sm font-medium text-emerald-900">
            <CheckCircle2 className="w-5 h-5 text-emerald-600 shrink-0" aria-hidden="true" />
            <span>
              {t('excel.importSuccess', {
                subjects: validationResult.subjectsImported,
                teachers: validationResult.teachersImported,
                rooms: validationResult.roomsImported,
                classes: validationResult.classesImported,
                lessons: validationResult.lessonsImported,
              })}
            </span>
          </div>
        )}
      </div>
    </Modal>
  );
};

export default ExcelImportModal;
