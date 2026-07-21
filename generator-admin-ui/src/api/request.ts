import axios, { type AxiosInstance, type InternalAxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import router from '@/router'

// 创建 Axios 实例（管理后台专用 baseURL = /admin-api）
const request: AxiosInstance = axios.create({
  baseURL: '/admin-api',
  timeout: 30000,
  headers: {
    'Content-Type': 'application/json',
  },
})

// 请求拦截器：自动附加 Token
request.interceptors.request.use(
  (config: InternalAxiosRequestConfig) => {
    const token = localStorage.getItem('token')
    if (token && config.headers) {
      config.headers.Authorization = `Bearer ${token}`
    }
    return config
  },
  (error) => Promise.reject(error),
)

// 响应拦截器：统一处理业务错误码
request.interceptors.response.use(
  (response) => {
    const { code, message, data } = response.data ?? {}
    if (code !== undefined && code !== 0) {
      ElMessage.error(message || '请求失败')
      // 1001 未登录 → 强制跳登录
      if (code === 1001) {
        localStorage.removeItem('token')
        localStorage.removeItem('adminName')
        router.push('/login')
      }
      return Promise.reject(new Error(message || 'Error'))
    }
    return data ?? response.data
  },
  (error) => {
    const msg = error.response?.data?.message || error.message || '网络异常'
    ElMessage.error(msg)
    return Promise.reject(error)
  },
)

export default request
