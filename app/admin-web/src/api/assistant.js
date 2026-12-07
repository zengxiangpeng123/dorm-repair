import { api } from './request'
export const assistantApi = {
  chat: (message) => api.post('/admin/assistant/chat', { message })
}
