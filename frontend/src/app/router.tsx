import type { ComponentType } from 'react'
import { createBrowserRouter, Navigate } from 'react-router'
import { AppLayout } from '@/components/layout/AppLayout'
import { LoginPage } from '@/pages/auth/LoginPage'
import { SignupPage } from '@/pages/auth/SignupPage'
import { DashboardPage } from '@/pages/DashboardPage'
import { NotFoundPage, RouteErrorPage } from '@/pages/NotFoundPage'
import { GuestOnly, RequireAuth } from './AuthGuards'
import { BookScope } from './BookScope'

/** 화면별 코드 분할: 첫 화면(로그인·대시보드) 외에는 필요할 때 불러온다 */
const page =
  <T,>(load: () => Promise<T>, pick: (m: T) => ComponentType) =>
  async () => ({ Component: pick(await load()) })

/**
 * 라우트 구조 — docs/API.md §5 화면 ↔ 라우트 표와 일치시킨다.
 * GuestOnly: 로그인 상태면 접근 불가 / RequireAuth: 비로그인이면 /login?redirect=...
 * BookScope: /books/:bookId 하위는 서버에서 구성원 권한을 확인한 뒤 렌더링
 */
export const router = createBrowserRouter([
  {
    errorElement: <RouteErrorPage />,
    children: [
      {
        element: <GuestOnly />,
        children: [
          { path: '/login', element: <LoginPage /> },
          { path: '/signup', element: <SignupPage /> },
          { path: '/forgot-password', lazy: page(() => import('@/pages/auth/ForgotPasswordPage'), (m) => m.ForgotPasswordPage) },
          // 간편 로그인으로 처음 온 사람의 닉네임·약관 동의 (D-37)
          { path: '/oauth/signup', lazy: page(() => import('@/pages/auth/OAuthSignupPage'), (m) => m.OAuthSignupPage) },
        ],
      },
      // 간편 로그인 결과 (서버가 돌려보냄). 로그인·연결 결과에 따라 이동하므로 로그인 여부와 관계없이 연다
      { path: '/oauth/result', lazy: page(() => import('@/pages/auth/OAuthResultPage'), (m) => m.OAuthResultPage) },
      // 로그인 여부와 관계없이 열리는 화면: 비밀번호 재설정 링크(D-31), 약관·처리방침(D-32)
      { path: '/reset-password', lazy: page(() => import('@/pages/auth/ResetPasswordPage'), (m) => m.ResetPasswordPage) },
      // 가입 이메일 인증 링크 (D-50)
      { path: '/verify-email', lazy: page(() => import('@/pages/auth/VerifyEmailPage'), (m) => m.VerifyEmailPage) },
      { path: '/terms', lazy: page(() => import('@/pages/legal/LegalPages'), (m) => m.TermsPage) },
      { path: '/privacy', lazy: page(() => import('@/pages/legal/LegalPages'), (m) => m.PrivacyPage) },
      // 안드로이드 문자 앱에서 결제 문자 공유받기 (D-54). 문자를 주소에서 먼저 치운 뒤 로그인을 직접 확인하므로
      // RequireAuth 밖에 둔다 (RequireAuth 는 비로그인이면 주소 전체를 로그인 화면 redirect 에 싣는다)
      { path: '/share', lazy: page(() => import('@/pages/transactions/ShareTargetPage'), (m) => m.ShareTargetPage) },
      {
        element: <RequireAuth />,
        children: [
          { path: '/invite/:code', lazy: page(() => import('@/pages/InvitePage'), (m) => m.InvitePage) },
          {
            element: <AppLayout />,
            children: [
              { index: true, element: <DashboardPage /> },
              { path: 'books', lazy: page(() => import('@/pages/books/BooksPage'), (m) => m.BooksPage) },
              {
                path: 'books/:bookId',
                element: <BookScope />,
                children: [
                  { index: true, element: <Navigate to="calendar" replace /> },
                  { path: 'calendar', lazy: page(() => import('@/pages/transactions/CalendarPage'), (m) => m.CalendarPage) },
                  { path: 'transactions', lazy: page(() => import('@/pages/transactions/TransactionListPage'), (m) => m.TransactionListPage) },
                  { path: 'transactions/new', lazy: page(() => import('@/pages/transactions/TransactionFormPage'), (m) => m.TransactionFormPage) },
                  { path: 'transactions/:txId', lazy: page(() => import('@/pages/transactions/TransactionDetailPage'), (m) => m.TransactionDetailPage) },
                  { path: 'import', lazy: page(() => import('@/pages/transactions/ImportPage'), (m) => m.ImportPage) },
                  { path: 'transactions/:txId/edit', lazy: page(() => import('@/pages/transactions/TransactionFormPage'), (m) => m.TransactionFormPage) },
                  { path: 'stats', lazy: page(() => import('@/pages/stats/StatsPage'), (m) => m.StatsPage) },
                  { path: 'budgets', lazy: page(() => import('@/pages/budgets/BudgetsPage'), (m) => m.BudgetsPage) },
                  { path: 'settlements', lazy: page(() => import('@/pages/settlements/SettlementsPage'), (m) => m.SettlementsPage) },
                  { path: 'settlements/:settlementId', lazy: page(() => import('@/pages/settlements/SettlementDetailPage'), (m) => m.SettlementDetailPage) },
                  { path: 'members', lazy: page(() => import('@/pages/books/MembersPage'), (m) => m.MembersPage) },
                  { path: 'categories', lazy: page(() => import('@/pages/books/CategoriesPage'), (m) => m.CategoriesPage) },
                ],
              },
              { path: 'settings', lazy: page(() => import('@/pages/SettingsPage'), (m) => m.SettingsPage) },
              { path: 'more', lazy: page(() => import('@/pages/MorePage'), (m) => m.MorePage) },
              { path: '*', element: <NotFoundPage /> },
            ],
          },
        ],
      },
    ],
  },
])
