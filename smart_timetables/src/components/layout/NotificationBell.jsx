import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { motion, AnimatePresence } from 'motion/react';
import { Bell, Check, CheckCheck } from 'lucide-react';
import notificationService from '../../services/notificationService';
import { expandPanelVariants, MOTION_DURATION, MOTION_EASE } from '../../motion';
import { Skeleton } from '../common/Skeleton';

export const NotificationBell = () => {
  const { t } = useTranslation();
  const containerRef = useRef(null);

  const [open, setOpen] = useState(false);
  const [unreadCount, setUnreadCount] = useState(0);
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(false);
  const [unreadOnly, setUnreadOnly] = useState(false);

  useEffect(() => {
    let active = true;
    const poll = () => {
      notificationService
        .getUnreadCount()
        .then((count) => {
          if (active) setUnreadCount(count);
        })
        .catch(() => {});
    };
    poll();
    const id = setInterval(poll, 30000);
    return () => {
      active = false;
      clearInterval(id);
    };
  }, []);

  useEffect(() => {
    const handleOutside = (e) => {
      if (containerRef.current && !containerRef.current.contains(e.target)) {
        setOpen(false);
      }
    };
    const handleKey = (e) => {
      if (e.key === 'Escape') setOpen(false);
    };
    document.addEventListener('mousedown', handleOutside);
    window.addEventListener('keydown', handleKey);
    return () => {
      document.removeEventListener('mousedown', handleOutside);
      window.removeEventListener('keydown', handleKey);
    };
  }, []);

  const fetchItems = async (filterUnread = unreadOnly) => {
    setLoading(true);
    try {
      const [pageRes, countRes] = await Promise.all([
        notificationService.listNotifications(filterUnread),
        notificationService.getUnreadCount(),
      ]);
      setItems(Array.isArray(pageRes?.content) ? pageRes.content : []);
      setUnreadCount(countRes);
    } catch {
      // keep existing items on transient failure
    } finally {
      setLoading(false);
    }
  };

  const handleToggleOpen = () => {
    const next = !open;
    setOpen(next);
    if (next) {
      fetchItems(unreadOnly);
    }
  };

  const handleMarkRead = async (notificationId) => {
    try {
      await notificationService.markAsRead(notificationId);
      setItems((prev) =>
        prev.map((n) => (n.id === notificationId ? { ...n, isRead: true } : n))
      );
      setUnreadCount((c) => Math.max(0, c - 1));
    } catch {
      // ignore
    }
  };

  const handleMarkAllRead = async () => {
    try {
      await notificationService.markAllAsRead();
      setItems((prev) => prev.map((n) => ({ ...n, isRead: true })));
      setUnreadCount(0);
    } catch {
      // ignore
    }
  };

  const formatTimestamp = (iso) => {
    if (!iso) return t('notifications.justNow');
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return '';
    return d.toLocaleString(undefined, {
      month: 'short',
      day: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
    });
  };

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        onClick={handleToggleOpen}
        aria-expanded={open}
        aria-haspopup="true"
        aria-label={t('notifications.title')}
        className="relative p-2 rounded-xl text-slate-500 hover:text-indigo-600 hover:bg-indigo-50 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 transition-colors cursor-pointer"
      >
        <Bell className="w-5 h-5" />
        <AnimatePresence>
          {unreadCount > 0 && (
            <motion.span
              initial={{ scale: 0.6, opacity: 0 }}
              animate={{ scale: 1, opacity: 1 }}
              exit={{ scale: 0.6, opacity: 0 }}
              transition={{ duration: MOTION_DURATION.instant, ease: MOTION_EASE }}
              className="absolute -top-0.5 -right-0.5 min-w-[18px] h-[18px] px-1 rounded-full bg-rose-600 text-white text-[10px] font-black flex items-center justify-center shadow-xs"
            >
              {unreadCount > 99 ? '99+' : unreadCount}
            </motion.span>
          )}
        </AnimatePresence>
      </button>

      <AnimatePresence>
        {open && (
          <motion.div
            variants={expandPanelVariants}
            initial="initial"
            animate="animate"
            exit="exit"
            style={{ transformOrigin: 'top right' }}
            role="dialog"
            aria-label={t('notifications.title')}
            className="absolute right-0 mt-2 w-80 sm:w-96 rounded-2xl border border-slate-200 bg-white shadow-xl z-50 overflow-hidden sinhala-tamil-safe"
          >
            <div className="px-4 py-3 border-b border-slate-100 flex items-center justify-between gap-2 bg-slate-50/70">
              <span className="text-sm font-bold text-slate-900">
                {t('notifications.title')}
              </span>
              <div className="flex items-center gap-2">
                <label className="inline-flex items-center gap-1.5 text-[11px] text-slate-600 cursor-pointer">
                  <input
                    type="checkbox"
                    checked={unreadOnly}
                    onChange={(e) => {
                      const val = e.target.checked;
                      setUnreadOnly(val);
                      fetchItems(val);
                    }}
                    className="rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
                  />
                  <span>{t('notifications.unreadOnly')}</span>
                </label>
                {unreadCount > 0 && (
                  <button
                    type="button"
                    onClick={handleMarkAllRead}
                    className="inline-flex items-center gap-1 text-[11px] font-bold text-indigo-600 hover:text-indigo-700 px-2 py-1 rounded-lg hover:bg-indigo-50 cursor-pointer"
                  >
                    <CheckCheck className="w-3.5 h-3.5" />
                    {t('notifications.markAllRead')}
                  </button>
                )}
              </div>
            </div>

            <div className="max-h-96 overflow-y-auto divide-y divide-slate-100">
              {loading ? (
                <div className="p-4 space-y-3">
                  <Skeleton className="h-12 w-full rounded-xl" />
                  <Skeleton className="h-12 w-full rounded-xl" />
                  <Skeleton className="h-12 w-full rounded-xl" />
                </div>
              ) : items.length === 0 ? (
                <div className="p-6 text-center">
                  <div className="text-sm font-bold text-slate-800">{t('notifications.empty')}</div>
                  <div className="text-xs text-slate-500 mt-1">{t('notifications.emptyDesc')}</div>
                </div>
              ) : (
                items.map((n) => (
                  <div
                    key={n.id}
                    className={`p-3.5 flex items-start gap-3 transition-colors ${
                      n.isRead ? 'bg-white' : 'bg-indigo-50/40'
                    }`}
                  >
                    <div
                      className={`w-2 h-2 rounded-full mt-1.5 shrink-0 ${
                        n.isRead ? 'bg-slate-200' : 'bg-indigo-600'
                      }`}
                    />
                    <div className="flex-1 min-w-0">
                      <div className="text-xs font-bold text-slate-900">{n.title}</div>
                      <p className="text-xs text-slate-700 mt-0.5 leading-relaxed">{n.message}</p>
                      <div className="text-[11px] text-slate-400 mt-1">
                        {formatTimestamp(n.createdAt)}
                      </div>
                    </div>
                    {!n.isRead && (
                      <button
                        type="button"
                        onClick={() => handleMarkRead(n.id)}
                        title={t('notifications.markRead')}
                        aria-label={t('notifications.markRead')}
                        className="p-1.5 rounded-lg text-indigo-600 hover:bg-indigo-100 shrink-0 cursor-pointer"
                      >
                        <Check className="w-3.5 h-3.5" />
                      </button>
                    )}
                  </div>
                ))
              )}
            </div>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
};

export default NotificationBell;
