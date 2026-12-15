// src/components/reports/ReportFilters.tsx
// ─────────────────────────────────────────────────────────────
//  Shared filter bar used by ALL report pages.
//  Renders: Date, Location, Tower (cascading), Employee Name.
//  Towers auto-reload when location changes via useLocationTower.
// ─────────────────────────────────────────────────────────────
import React, { useRef } from 'react';
//import { EmployeeSuggestion } from '../../service/adminApi';
import type { EmployeeSuggestion } from '../../service/adminApi';

export interface ReportFiltersProps {
  // Date
  date: string;
  onDateChange: (d: string) => void;

  // Location
  locations: string[];
  location: string;
  loadingLocations?: boolean;
  onLocationChange: (loc: string) => void;

  // Tower (optional – some pages don't need tower)
  showTower?: boolean;
  towers?: string[];
  tower?: string;
  loadingTowers?: boolean;
  onTowerChange?: (t: string) => void;

  // Employee search (optional)
  showEmployee?: boolean;
  employeeName?: string;
  onEmployeeNameChange?: (name: string) => void;
  suggestions?: EmployeeSuggestion[];
  showSuggestions?: boolean;
  highlightIndex?: number;
  onSelectSuggestion?: (s: EmployeeSuggestion) => void;
  onKeyDownSuggestions?: (e: React.KeyboardEvent<HTMLInputElement>) => void;

  // Extra controls rendered at the end (e.g. Shift, All checkbox, Format)
  extraControls?: React.ReactNode;

  // Actions slot (e.g. Download, Refresh buttons)
  actions?: React.ReactNode;
}

const ReportFilters: React.FC<ReportFiltersProps> = ({
  date, onDateChange,
  locations, location, loadingLocations, onLocationChange,
  showTower = false, towers = [], tower = 'All', loadingTowers, onTowerChange,
  showEmployee = false, employeeName = '', onEmployeeNameChange,
  suggestions = [], showSuggestions = false, highlightIndex = -1,
  onSelectSuggestion, onKeyDownSuggestions,
  extraControls,
  actions,
}) => {
  const inputRef     = useRef<HTMLInputElement | null>(null);
  const wrapperRef   = useRef<HTMLDivElement | null>(null);

  return (
    <div className="card report-filters">
      <div className="card-body">
        <div className="row g-3 align-items-end">

          {/* Date */}
          <div className="col-md-2 col-sm-6">
            <label className="form-label">Date</label>
            <input
              type="date"
              className="form-control"
              value={date}
              onChange={(e) => onDateChange(e.target.value)}
            />
          </div>

          {/* Location */}
          <div className="col-md-2 col-sm-6">
            <label className="form-label">
              Location {loadingLocations && <span className="spinner-border spinner-border-sm ms-1" />}
            </label>
            <select
              className="form-select"
              value={location}
              onChange={(e) => onLocationChange(e.target.value)}
              disabled={loadingLocations}
            >
              {locations.length === 0
                ? <option value="">No locations</option>
                : locations.map((loc) => <option key={loc} value={loc}>{loc}</option>)
              }
            </select>
          </div>

          {/* Tower (cascading) */}
          {showTower && (
            <div className="col-md-2 col-sm-6">
              <label className="form-label">
                Tower {loadingTowers && <span className="spinner-border spinner-border-sm ms-1" />}
              </label>
              <select
                className="form-select"
                value={tower}
                onChange={(e) => onTowerChange?.(e.target.value)}
                disabled={loadingTowers}
              >
                {towers.map((t) => <option key={t} value={t}>{t}</option>)}
              </select>
            </div>
          )}

          {/* Employee name autocomplete */}
          {showEmployee && (
            <div className="col-md-3 col-sm-12" ref={wrapperRef} style={{ position: 'relative' }}>
              <label className="form-label">Employee Name</label>
              <input
                ref={inputRef}
                type="text"
                className="form-control"
                placeholder="Start typing..."
                value={employeeName}
                onChange={(e) => onEmployeeNameChange?.(e.target.value)}
                onKeyDown={onKeyDownSuggestions}
                autoComplete="off"
              />
              {showSuggestions && suggestions.length > 0 && (
                <ul className="list-group suggestions-dropdown">
                  {suggestions.map((s, i) => (
                    <li
                      key={`${s.id}-${i}`}
                      className={`list-group-item list-group-item-action ${i === highlightIndex ? 'active' : ''}`}
                      onMouseDown={(ev) => { ev.preventDefault(); onSelectSuggestion?.(s); }}
                    >
                      <div><strong>{s.name}</strong></div>
                      <div className="text-muted small">{s.location ?? '—'}</div>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          )}

          {/* Extra controls slot */}
          {extraControls}

          {/* Actions slot */}
          {actions && (
            <div className="col-md-auto d-flex align-items-end gap-2">
              {actions}
            </div>
          )}
        </div>
      </div>
    </div>
  );
};

export default ReportFilters;