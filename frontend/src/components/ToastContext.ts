import { createContext, useContext } from 'react'

export type ToastKind = 'success' | 'error'

export const ToastContext = createContext<
  ((message: string, kind?: ToastKind) => void) | null
>(null)

export function useToast() {
  const notify = useContext(ToastContext)
  if (!notify) {
    throw new Error('useToast must be used within ToastProvider')
  }
  return notify
}
