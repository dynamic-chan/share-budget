import { QueryClient } from '@tanstack/react-query'
import { ApiError } from '@/api/client'

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      // 4xx(권한·검증 오류)는 재시도해도 결과가 같으므로 재시도하지 않는다
      retry: (failureCount, error) => {
        if (error instanceof ApiError && error.isClientError) return false
        return failureCount < 2
      },
    },
    mutations: {
      retry: false,
    },
  },
})
