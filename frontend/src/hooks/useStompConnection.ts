import { useEffect } from 'react'
import { useAuthStore } from '../store/authStore'
import { connectStomp, disconnectStomp } from '../ws/stompClient'

export function useStompConnection(): void {
  const accessToken = useAuthStore((state) => state.accessToken)

  useEffect(() => {
    if (!accessToken) {
      disconnectStomp()
      return
    }
    connectStomp(accessToken)
    return () => disconnectStomp()
  }, [accessToken])
}
