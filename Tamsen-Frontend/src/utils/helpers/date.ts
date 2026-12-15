/**
 * Returns today's date as an IST (Asia/Kolkata, UTC+5:30) date string
 * in YYYY-MM-DD format. This matches what the backend expects:
 * MySQL's CURDATE() uses the session timezone (Asia/Calcutta/IST),
 * so the frontend must send dates in IST, not UTC.
 */
export const todayIST = (): string => {
  return new Date()
    .toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' }); // en-CA gives YYYY-MM-DD
};

/**
 * Formats any Date as an IST YYYY-MM-DD string for API calls.
 */
export const toISTDate = (date: Date): string => {
  return date.toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });
};

export const formatDate = (date: Date | string): string => {
  const dateObj = typeof date === 'string' ? new Date(date) : date;
  return dateObj.toLocaleDateString('en-US', {
    year: 'numeric',
    month: 'short',
    day: '2-digit'
  });
};

export const getRelativeTime = (date: Date | string): string => {
  const dateObj = typeof date === 'string' ? new Date(date) : date;
  const now = new Date();
  const diffInSeconds = Math.floor((now.getTime() - dateObj.getTime()) / 1000);
  
  if (diffInSeconds < 60) return 'Just now';
  if (diffInSeconds < 3600) return `${Math.floor(diffInSeconds / 60)} minutes ago`;
  if (diffInSeconds < 86400) return `${Math.floor(diffInSeconds / 3600)} hours ago`;
  if (diffInSeconds < 2592000) return `${Math.floor(diffInSeconds / 86400)} days ago`;
  
  return formatDate(dateObj);
};
