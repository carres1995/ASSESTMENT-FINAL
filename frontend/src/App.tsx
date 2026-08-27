import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { useAuthStore } from './store/authStore'
import { useStompConnection } from './hooks/useStompConnection'
import { LoginPage } from './features/auth/LoginPage'
import { AppLayout } from './layouts/AppLayout'
import './i18n'

const queryClient = new QueryClient({
  defaultOptions: { queries: { retry: 1, staleTime: 10_000 } },
})

function Gate() {
  const accessToken = useAuthStore((state) => state.accessToken)
  useStompConnection()

  return accessToken ? <AppLayout /> : <LoginPage />
}

function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <Gate />
    </QueryClientProvider>
  )
}

export default App
