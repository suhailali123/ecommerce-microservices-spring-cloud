import {
  createContext,
  useCallback,
  useContext,
  useState,
  type ReactNode,
} from 'react'

type ToastMessage = {
  id: number
  message: string
  kind: 'success' | 'error'
}

type ToastContextValue = {
  notify: (message: string, kind?: ToastMessage['kind']) => void
}

const ToastContext = createContext<ToastContextValue | null>(null)

type ToastProviderProps = {
  children: ReactNode
}

export function ToastProvider({ children }: ToastProviderProps) {
  const [messages, setMessages] = useState<ToastMessage[]>([])
  const notify = useCallback(
    (message: string, kind: ToastMessage['kind'] = 'success') => {
      const id = Date.now() + Math.random()
      setMessages((current) => [...current, { id, message, kind }])
      window.setTimeout(
        () => setMessages((current) => current.filter((item) => item.id !== id)),
        5000,
      )
    },
    [],
  )

  return (
    <ToastContext.Provider value={{ notify }}>
      {children}
      <div
        aria-live="polite"
        className="fixed right-4 top-4 z-50 flex w-full max-w-sm flex-col gap-2"
      >
        {messages.map((item) => (
          <div
            className={`rounded-lg px-4 py-3 text-white shadow-lg ${
              item.kind === 'error' ? 'bg-red-700' : 'bg-green-700'
            }`}
            key={item.id}
            role={item.kind === 'error' ? 'alert' : 'status'}
          >
            {item.message}
          </div>
        ))}
      </div>
    </ToastContext.Provider>
  )
}

export function useToast() {
  const toast = useContext(ToastContext)
  if (!toast) {
    throw new Error('useToast must be used within ToastProvider')
  }
  return toast.notify
}
