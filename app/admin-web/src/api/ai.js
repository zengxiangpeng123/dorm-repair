import { api } from './request'
export const aiSettingsApi = {
  get: () => api.get('/admin/ai/config'),
  save: (body) => api.put('/admin/ai/config', body),
  test: (body) => api.post('/admin/ai/config/test', body)
}
