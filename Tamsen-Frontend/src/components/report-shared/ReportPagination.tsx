import React from 'react';

interface ReportPaginationProps {
  page: number;
  totalPages: number;
  total: number;
  pageSize: number;
  loading: boolean;
  onPageChange: (page: number) => void;
  pageSizeOptions?: number[];
  onPageSizeChange?: (pageSize: number) => void;
  previousLabel?: string;
  nextLabel?: string;
}

const ReportPagination: React.FC<ReportPaginationProps> = ({
  page,
  totalPages,
  total,
  pageSize,
  loading,
  onPageChange,
  pageSizeOptions,
  onPageSizeChange,
  previousLabel = 'Prev',
  nextLabel = 'Next',
}) => {
  if (total <= 0) return null;

  const start = (page - 1) * pageSize + 1;
  const end = Math.min(page * pageSize, total);

  return (
    <div className="report-pagination">
      <span className="page-info">
        Page <strong>{page}</strong> of <strong>{Math.max(totalPages, 1)}</strong>
        &nbsp;&middot;&nbsp; Total <strong>{total}</strong> records
      </span>
      <div className="btn-group">
        <button
          type="button"
          className="btn btn-outline-primary btn-sm"
          disabled={page <= 1 || loading}
          onClick={() => onPageChange(page - 1)}
        >{previousLabel}</button>
        {Array.from({ length: Math.min(5, totalPages) }, (_, i) => {
          const firstPage = Math.max(1, Math.min(page - 2, totalPages - 4));
          const pageNumber = firstPage + i;
          return (
            <button
              type="button"
              key={pageNumber}
              className={`btn btn-sm ${pageNumber === page ? 'btn-primary' : 'btn-outline-primary'}`}
              onClick={() => onPageChange(pageNumber)}
              disabled={loading}
              aria-current={pageNumber === page ? 'page' : undefined}
            >{pageNumber}</button>
          );
        })}
        <button
          type="button"
          className="btn btn-outline-primary btn-sm"
          disabled={page >= totalPages || loading}
          onClick={() => onPageChange(page + 1)}
        >{nextLabel}</button>
      </div>
      <div className="d-flex align-items-center gap-2">
        <span className="page-info">
          Showing <strong>{start}</strong>&ndash;<strong>{end}</strong>
        </span>
        {pageSizeOptions && onPageSizeChange && (
          <label className="d-flex align-items-center gap-2 mb-0 page-info">
            Rows
            <select
              className="form-select form-select-sm"
              aria-label="Page size"
              value={pageSize}
              disabled={loading}
              onChange={(event) => onPageSizeChange(Number(event.target.value))}
              style={{ width: 76 }}
            >
              {pageSizeOptions.map((option) => (
                <option key={option} value={option}>{option}</option>
              ))}
            </select>
          </label>
        )}
      </div>
    </div>
  );
};

export default ReportPagination;
