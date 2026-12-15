import { toast } from 'react-toastify';

let _toastId: string | number | null = null;

type ToastType = 'success' | 'error' | 'info' | 'warning';

export const showToast = (msg: string, type: ToastType = 'error') => {
  if (_toastId) toast.dismiss(_toastId);
  _toastId = toast[type](msg, { autoClose: 2800 });
};
