// src/utils/reportUtils.ts
export type ReportFormat = 'pdf' | 'csv' | 'excel' | string;

export interface CommonParamsInput {
  date: string;
  location?: string;
  tower?: string;
  employeeNo?: string;
  intervalMinutes?: number;
  page?: number;
  size?: number;
}

export const normalizeTowerParam = (t?: string): string => {
  if (!t) return 'All';
  const trimmed = t.trim();
  if (trimmed.length === 0) return 'All';
  return trimmed.toUpperCase() === 'ALL' ? 'All' : trimmed;
};

export const getAcceptHeader = (fmt: ReportFormat): string => {
  const f = (fmt || '').toString().trim().toLowerCase();
  if (f === 'pdf') return 'application/pdf';
  if (f === 'csv') return 'text/csv; charset=utf-8';
  if (f === 'excel' || f === 'xlsx') return 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';
  return 'application/octet-stream';
};

export const commonParams = ({
  date,
  location,
  tower,
  employeeNo,
  intervalMinutes,
  page,
  size
}: CommonParamsInput) => ({
  date,
  location: (location || 'MVL').trim(),
  tower: normalizeTowerParam(tower),
  employeeNo: (employeeNo || '').trim(),
  intervalMinutes: intervalMinutes ?? 15,
  page: page ?? 1,
  size: size ?? 15
});

export const buildQueryString = (params: Record<string, any>): string => {
  const qp = new URLSearchParams();
  Object.entries(params).forEach(([k, v]) => {
    if (v === undefined || v === null) return;
    const s = String(v).trim();
    if (s.length === 0) return;
    qp.set(k, s);
  });
  return qp.toString();
};

export const extractFilename = (contentDisposition?: string, fallback?: string): string => {
  if (!contentDisposition) return fallback || 'report';
  const filenameStar = /filename\*\s*=\s*UTF-8''([^;]+)/i.exec(contentDisposition);
  if (filenameStar && filenameStar[1]) {
    try { return decodeURIComponent(filenameStar[1]); } catch { return filenameStar[1]; }
  }
  const filename = /filename\s*=\s*"?([^";]+)"?/i.exec(contentDisposition);
  if (filename && filename[1]) return filename[1];
  return fallback || 'report';
};
