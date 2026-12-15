// src/components/reports/DateRangePicker.tsx
// Shared date range picker: shows Today / Yesterday / Custom From–To
import React from 'react';
import { todayIST, toISTDate } from '../../utils/helpers/date';

export type DateMode = 'today' | 'yesterday' | 'custom';

export interface DateRange {
  mode:     DateMode;
  date:     string;   // effective single date (for APIs that take ?date=)
  fromDate: string;   // range start
  toDate:   string;   // range end
}

const fmt = (d: Date) => toISTDate(d);
const today     = () => todayIST();
const yesterday = () => { const d = new Date(); d.setDate(d.getDate() - 1); return fmt(d); };

// eslint-disable-next-line react-refresh/only-export-components
export function initDateRange(mode: DateMode = 'today'): DateRange {
  const t = today();
  const y = yesterday();
  if (mode === 'yesterday') return { mode, date: y, fromDate: y, toDate: y };
  return { mode: 'today', date: t, fromDate: t, toDate: t };
}

interface Props {
  value:    DateRange;
  onChange: (r: DateRange) => void;
}

const IconCalendar = () => (
  <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <rect x="3" y="4" width="18" height="18" rx="2"/><line x1="16" y1="2" x2="16" y2="6"/><line x1="8" y1="2" x2="8" y2="6"/><line x1="3" y1="10" x2="21" y2="10"/>
  </svg>
);

export const DateRangePicker: React.FC<Props> = ({ value, onChange }) => {
  const t = today();
  const y = yesterday();

  const setMode = (mode: DateMode) => {
    if (mode === 'today')     onChange({ mode, date: t, fromDate: t, toDate: t });
    if (mode === 'yesterday') onChange({ mode, date: y, fromDate: y, toDate: y });
    if (mode === 'custom')    onChange({ ...value, mode });
  };

  const setFrom = (from: string) => {
    const to = value.toDate < from ? from : value.toDate;
    onChange({ mode: 'custom', date: from, fromDate: from, toDate: to });
  };
  const setTo = (to: string) => {
    const from = value.fromDate > to ? to : value.fromDate;
    onChange({ mode: 'custom', date: from, fromDate: from, toDate: to });
  };

  return (
    <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
      {/* Quick-select chips */}
      <div className="drp-chips">
        {(['today', 'yesterday', 'custom'] as DateMode[]).map((m) => (
          <button
            key={m}
            type="button"
            className={`drp-chip${value.mode === m ? ' drp-chip--active' : ''}`}
            onClick={() => setMode(m)}
          >
            {m === 'today' ? 'Today' : m === 'yesterday' ? 'Yesterday' : 'Custom'}
          </button>
        ))}
      </div>

      {/* Date inputs */}
      {value.mode === 'custom' ? (
        <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
          <label className="form-label mb-0" style={{ fontSize: 11, whiteSpace: 'nowrap' }}>
            <IconCalendar /> From
          </label>
          <input
            type="date"
            className="form-control"
            style={{ width: 140, height: 36 }}
            value={value.fromDate}
            max={today()}
            onChange={(e) => setFrom(e.target.value)}
          />
          <span style={{ color: 'var(--rpt-text-muted)', fontSize: 13 }}>→</span>
          <label className="form-label mb-0" style={{ fontSize: 11, whiteSpace: 'nowrap' }}>To</label>
          <input
            type="date"
            className="form-control"
            style={{ width: 140, height: 36 }}
            value={value.toDate}
            min={value.fromDate}
            max={today()}
            onChange={(e) => setTo(e.target.value)}
          />
        </div>
      ) : (
        <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
          <label className="form-label mb-0" style={{ fontSize: 11 }}><IconCalendar /> Date</label>
          <input
            type="date"
            className="form-control"
            style={{ width: 150, height: 36 }}
            value={value.date}
            max={today()}
            onChange={(e) => {
              const d = e.target.value;
              onChange({ mode: 'custom', date: d, fromDate: d, toDate: d });
            }}
          />
        </div>
      )}
    </div>
  );
};

/* ── Inline CSS (append to style.css or inject here) ── */
export const DATE_RANGE_CSS = `
.drp-chips {
  display: flex;
  gap: 4px;
}
.drp-chip {
  height: 36px;
  padding: 0 14px;
  border-radius: 6px;
  border: 1.5px solid var(--rpt-border);
  background: var(--rpt-surface-2);
  color: var(--rpt-text-secondary);
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
  transition: all .15s;
  white-space: nowrap;
}
.drp-chip:hover {
  border-color: var(--rpt-accent);
  color: var(--rpt-accent);
  background: var(--rpt-info-bg);
}
.drp-chip--active {
  background: var(--rpt-accent) !important;
  color: #fff !important;
  border-color: var(--rpt-accent) !important;
}
`;