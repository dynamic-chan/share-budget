import { request } from './client'

export interface PingResponse {
  status: string
  serverTime: string
}

export const systemApi = {
  ping: () => request<PingResponse>({ method: 'GET', url: '/system/ping' }),
}
