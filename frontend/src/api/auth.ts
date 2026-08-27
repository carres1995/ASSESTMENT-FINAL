import axios from 'axios'
import type { LoginResponse } from '../types'

export async function login(email: string, password: string): Promise<LoginResponse> {
  const response = await axios.post<LoginResponse>('/api/v1/auth/login', { email, password })
  return response.data
}
