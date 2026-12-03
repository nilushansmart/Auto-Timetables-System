import React from 'react';
import { motion } from 'motion/react';

export const Skeleton = ({ className = 'h-4 w-full rounded-lg' }) => (
  <motion.div
    aria-hidden="true"
    initial={{ opacity: 0.55 }}
    animate={{ opacity: [0.55, 0.9, 0.55] }}
    transition={{ duration: 1.4, repeat: Infinity, ease: 'easeInOut' }}
    className={`bg-slate-200/80 ${className}`}
  />
);

export const TableSkeleton = ({ rows = 5, columns = 5 }) => (
  <div
    role="status"
    aria-busy="true"
    aria-label="Loading table data"
    className="rounded-2xl border border-slate-200 bg-white overflow-hidden shadow-xs"
  >
    <div className="bg-slate-50/90 border-b border-slate-200 px-4 py-3.5 grid gap-4" style={{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }}>
      {Array.from({ length: columns }).map((_, idx) => (
        <Skeleton key={idx} className="h-3.5 w-3/4 rounded-md" />
      ))}
    </div>
    <div className="divide-y divide-slate-100">
      {Array.from({ length: rows }).map((_, rIdx) => (
        <div
          key={rIdx}
          className="px-4 py-4 grid gap-4 items-center"
          style={{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }}
        >
          {Array.from({ length: columns }).map((__, cIdx) => (
            <Skeleton
              key={cIdx}
              className={`h-4 rounded-md ${cIdx === 0 ? 'w-5/6' : 'w-2/3'}`}
            />
          ))}
        </div>
      ))}
    </div>
  </div>
);

export const CardGridSkeleton = ({ cards = 3 }) => (
  <div
    role="status"
    aria-busy="true"
    aria-label="Loading cards"
    className="grid grid-cols-1 md:grid-cols-3 gap-4"
  >
    {Array.from({ length: cards }).map((_, idx) => (
      <div
        key={idx}
        className="rounded-2xl border border-slate-200 bg-white p-5 space-y-3 shadow-xs"
      >
        <Skeleton className="h-4 w-1/3 rounded-md" />
        <Skeleton className="h-7 w-1/2 rounded-lg" />
        <Skeleton className="h-3.5 w-3/4 rounded-md" />
      </div>
    ))}
  </div>
);

export const DetailSkeleton = () => (
  <div role="status" aria-busy="true" aria-label="Loading details" className="space-y-6">
    <div className="rounded-2xl border border-slate-200 bg-white p-6 space-y-3">
      <Skeleton className="h-6 w-1/3 rounded-lg" />
      <Skeleton className="h-4 w-1/2 rounded-md" />
    </div>
    <CardGridSkeleton cards={4} />
    <TableSkeleton rows={4} columns={5} />
  </div>
);

export default Skeleton;
