import React from 'react';

export const ReportLoadingSkeleton: React.FC<{ rows?: number; cols?: number }> = ({ rows = 8, cols = 4 }) => (
  <>
    {Array.from({ length: rows }, (_, i) => (
      <tr key={i} className="rpt-loading-row">
        {Array.from({ length: cols }, (_, j) => <td key={j}>&nbsp;</td>)}
      </tr>
    ))}
  </>
);

export const ReportEmptyState: React.FC<{
  icon?: React.ReactNode;
  message: React.ReactNode;
  colSpan?: number;
}> = ({ icon, message, colSpan = 4 }) => (
  <tr>
    <td colSpan={colSpan}>
      <div className="rpt-empty-state">
        {icon ?? (
          <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5">
            <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/>
            <circle cx="12" cy="7" r="4"/>
          </svg>
        )}
        <p>{message}</p>
      </div>
    </td>
  </tr>
);
