import { isRouteErrorResponse, Link, useRouteError } from 'react-router'
import { Card } from '@/components/ui/Card'
import { EmptyState, ErrorState } from '@/components/ui/StateViews'

export function NotFoundPage() {
  return (
    <Card>
      <EmptyState
        title="페이지를 찾을 수 없어요"
        description="주소가 바뀌었거나 접근할 수 없는 페이지입니다."
        action={
          <Link
            to="/"
            className="inline-flex h-11 items-center rounded-xl bg-surface px-4 text-sm font-semibold ring-1 ring-line hover:bg-canvas"
          >
            홈으로
          </Link>
        }
      />
    </Card>
  )
}

/** 라우트 렌더링 중 예외 발생 시 */
export function RouteErrorPage() {
  const error = useRouteError()
  const notFound = isRouteErrorResponse(error) && error.status === 404

  return (
    <div className="mx-auto max-w-lg px-4 py-16">
      <Card>
        {notFound ? (
          <EmptyState title="페이지를 찾을 수 없어요" />
        ) : (
          <ErrorState
            title="화면을 표시하는 중 문제가 발생했어요"
            message="잠시 후 다시 시도해 주세요."
            onRetry={() => window.location.reload()}
          />
        )}
      </Card>
    </div>
  )
}
