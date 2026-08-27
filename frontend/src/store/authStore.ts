import { create } from 'zustand'
import { persist } from 'zustand/middleware'

interface AuthState {
  userId: string | null
  accessToken: string | null
  refreshToken: string | null
  setSession: (session: { userId: string; accessToken: string; refreshToken: string }) => void
  clear: () => void
}

export const useAuthStore = create<AuthState>()(
  persist(
    (set) => ({
      userId: null,
      accessToken: null,
      refreshToken: null,
      setSession: ({ userId, accessToken, refreshToken }) =>
        set({ userId, accessToken, refreshToken }),
      clear: () => set({ userId: null, accessToken: null, refreshToken: null }),
    }),
    { name: 'riwi-auth' },
  ),
)
