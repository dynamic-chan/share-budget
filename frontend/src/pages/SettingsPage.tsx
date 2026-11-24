import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { toApiError } from '@/api/client'
import { applySession, clearSession } from '@/api/session'
import { usersApi, type LoginMethods, type OAuthProviderId, type Theme } from '@/api/users'
import { SegmentedControl } from '@/components/ui/SegmentedControl'
import { applyTheme, storedTheme } from '@/lib/theme'
import { PageHeader } from '@/components/layout/PageHeader'
import { Button } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { ConfirmDialog } from '@/components/ui/ConfirmDialog'
import { FormAlert } from '@/components/ui/FormAlert'
import { Icon } from '@/components/ui/Icon'
import { ErrorState, LoadingState } from '@/components/ui/StateViews'
import { TextField } from '@/components/ui/TextField'
import { ProviderLogo } from '@/features/auth/SocialLoginButtons'
import { useLogout } from '@/features/auth/useLogout'
import { useInstallApp } from '@/features/pwa/useInstallApp'
import { compactErrors, PASSWORD_HINT, validateNickname, validatePassword } from '@/lib/validation'
import { useAuthStore } from '@/stores/authStore'

export function SettingsPage() {
  return (
    <>
      <PageHeader title="설정" />
      {/* grid-cols-1(minmax(0,1fr)): 긴 이메일 등이 카드를 화면 밖으로 밀어내지 않게 */}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <ProfileSection />
        <LoginMethodsSection />
        <AppearanceSection />
        <InstallSection />
        <PasswordSection />
        <AccountSection />
      </div>
    </>
  )
}

function ProfileSection() {
  const user = useAuthStore((s) => s.user)
  const setUser = useAuthStore((s) => s.setUser)
  const [nickname, setNickname] = useState(user?.nickname ?? '')
  const [error, setError] = useState<string>()

  const save = useMutation({
    mutationFn: usersApi.updateProfile,
    onSuccess: setUser,
    onError: (e) => setError(toApiError(e).fieldErrorMap.nickname ?? toApiError(e).message),
  })

  const onSubmit = (event: FormEvent) => {
    event.preventDefault()
    const invalid = validateNickname(nickname)
    setError(invalid)
    if (!invalid) save.mutate({ nickname: nickname.trim() })
  }

  return (
    <Card title="프로필">
      <form noValidate onSubmit={onSubmit} className="space-y-4">
        <TextField label="이메일" value={user?.email ?? '없음 (간편 로그인 계정)'} disabled readOnly />
        <TextField
          label="닉네임"
          maxLength={30}
          value={nickname}
          onChange={(e) => {
            setNickname(e.target.value)
            setError(undefined)
            save.reset()
          }}
          error={error}
          hint={save.isSuccess ? '저장했어요.' : undefined}
          hintTone="success"
        />
        <Button type="submit" disabled={save.isPending || nickname.trim() === user?.nickname}>
          {save.isPending ? '저장 중…' : '닉네임 저장'}
        </Button>
      </form>
    </Card>
  )
}

const LOGIN_METHODS_KEY = ['login-methods']

/** 로그인 수단 (D-37): 이메일·비밀번호와 카카오·구글 연결 상태. 연결은 제공자 화면을 다녀와 /oauth/result 로 돌아온다 */
function LoginMethodsSection() {
  const notice = (useLocation().state as { notice?: string } | null)?.notice
  const queryClient = useQueryClient()
  const methods = useQuery({ queryKey: LOGIN_METHODS_KEY, queryFn: usersApi.loginMethods })
  const [unlinking, setUnlinking] = useState<LoginMethods['providers'][number] | null>(null)

  const link = useMutation({
    mutationFn: (provider: OAuthProviderId) => usersApi.startLink(provider, '/settings'),
    onSuccess: ({ authorizationUrl }) => window.location.assign(authorizationUrl),
  })
  const unlink = useMutation({
    mutationFn: usersApi.unlink,
    onSuccess: () => {
      setUnlinking(null)
      void queryClient.invalidateQueries({ queryKey: LOGIN_METHODS_KEY })
    },
  })

  return (
    <Card title="로그인 수단">
      {notice && <div className="mb-4"><FormAlert tone="info">{notice}</FormAlert></div>}
      {methods.isPending && <LoadingState lines={2} />}
      {methods.isError && <ErrorState message={toApiError(methods.error).message} onRetry={() => void methods.refetch()} />}
      {methods.data && (
        <ul className="divide-y divide-line">
          <li className="flex items-center gap-3 py-3">
            <span className="grid size-9 shrink-0 place-items-center rounded-full bg-canvas text-ink-muted">
              <Icon name="mail" size={18} />
            </span>
            <div className="min-w-0 flex-1 text-sm">
              <p className="font-semibold">이메일·비밀번호</p>
              {methods.data.email && <p className="truncate text-ink-muted">{methods.data.email}</p>}
              <p className="text-ink-muted">{passwordMethodText(methods.data)}</p>
            </div>
          </li>
          {methods.data.providers.map((p) => {
            // 서버 규칙(LAST_LOGIN_METHOD)과 같다: 비밀번호 로그인을 못 쓰는데 연결이 이것 하나면 해제 불가
            const onlyMethod = p.linked && !(methods.data.hasPassword && methods.data.email)
              && methods.data.providers.filter((x) => x.linked).length <= 1
            return (
            <li key={p.provider} className="flex items-center gap-3 py-3">
              <span
                className={
                  p.provider === 'kakao'
                    ? 'grid size-9 shrink-0 place-items-center rounded-full bg-kakao text-on-kakao'
                    : 'grid size-9 shrink-0 place-items-center rounded-full bg-surface ring-1 ring-line'
                }
              >
                <ProviderLogo provider={p.provider} size={18} />
              </span>
              <div className="min-w-0 flex-1 text-sm">
                <p className="font-semibold">{p.label}</p>
                <p className="truncate text-ink-muted">
                  {p.linked ? (p.email ?? '연결됨') : p.enabled ? '연결되지 않음' : '지금은 연결할 수 없어요'}
                </p>
                {onlyMethod && (
                  <p className="text-ink-muted">
                    유일한 로그인 수단이라 해제할 수 없어요.{' '}
                    {methods.data.email ? '비밀번호를 만들거나 ' : ''}다른 로그인 수단을 먼저 연결해 주세요.
                  </p>
                )}
              </div>
              {p.linked ? (
                <Button variant="ghost" disabled={onlyMethod} onClick={() => setUnlinking(p)}>해제</Button>
              ) : (
                <Button variant="secondary" disabled={!p.enabled || link.isPending} onClick={() => link.mutate(p.provider)}>
                  연결
                </Button>
              )}
            </li>
            )
          })}
        </ul>
      )}
      {link.isError && <div className="mt-3"><FormAlert>{toApiError(link.error).message}</FormAlert></div>}

      <ConfirmDialog
        open={unlinking != null}
        title={`${unlinking?.label ?? ''} 연결을 해제할까요?`}
        description="해제하면 이 계정으로는 더 이상 로그인할 수 없어요. 언제든 다시 연결할 수 있어요."
        confirmLabel="해제하기"
        pending={unlink.isPending}
        onConfirm={() => unlinking && unlink.mutate(unlinking.provider)}
        onClose={() => {
          setUnlinking(null)
          unlink.reset()
        }}
      >
        {unlink.error && <FormAlert>{toApiError(unlink.error).message}</FormAlert>}
      </ConfirmDialog>
    </Card>
  )
}

function passwordMethodText(m: LoginMethods) {
  if (!m.email) return '이메일이 없는 계정이라 쓸 수 없어요'
  return m.hasPassword ? '사용 중' : '비밀번호를 만들면 쓸 수 있어요'
}

const THEME_OPTIONS = [
  { value: 'SYSTEM', label: '시스템' },
  { value: 'LIGHT', label: '라이트' },
  { value: 'DARK', label: '다크' },
] as const

/** 화면 테마: 고르면 바로 적용하고 서버 설정에 저장한다 (다른 기기에서도 유지) */
function AppearanceSection() {
  const queryClient = useQueryClient()
  const settings = useQuery({ queryKey: ['settings'], queryFn: usersApi.settings, staleTime: Infinity })
  const [theme, setTheme] = useState<Theme>(() => storedTheme())

  const save = useMutation({
    mutationFn: (next: Theme) => {
      const s = settings.data!
      return usersApi.updateSettings({
        weekStartDay: s.weekStartDay,
        theme: next,
        notifyNewTransaction: s.notifyNewTransaction,
        notifyBudgetExceeded: s.notifyBudgetExceeded,
        notifySettlement: s.notifySettlement,
      })
    },
    onSuccess: (data) => queryClient.setQueryData(['settings'], data),
  })

  const change = (next: Theme) => {
    setTheme(next)
    applyTheme(next)   // 저장 응답을 기다리지 않고 바로 반영
    if (settings.data) save.mutate(next)
  }

  return (
    <Card title="화면 테마">
      <SegmentedControl label="화면 테마" options={THEME_OPTIONS} value={settings.data?.theme ?? theme} onChange={change} />
      <p className="mt-3 text-sm text-ink-muted">
        {(settings.data?.theme ?? theme) === 'SYSTEM' ? '기기의 라이트·다크 설정을 따라요.' : '이 계정으로 로그인한 모든 기기에 적용돼요.'}
      </p>
      {save.isError && <div className="mt-3"><FormAlert>{toApiError(save.error).message}</FormAlert></div>}
    </Card>
  )
}

/** 앱 설치 (D-33). 대시보드 안내 띠를 닫았어도 여기서는 언제든 설치할 수 있다 */
function InstallSection() {
  const { mode, alreadyInstalled, canReinstall, start, guideDialog } = useInstallApp()

  return (
    <Card title="앱 설치">
      {canReinstall ? (
        <>
          <p className="text-sm text-ink-muted">이 기기에 설치했어요. 홈 화면의 같이가 아이콘으로 열어 주세요.</p>
          <Button variant="secondary" onClick={start} className="mt-4">
            <Icon name="download" size={18} />
            아이콘을 지웠다면 다시 설치
          </Button>
        </>
      ) : alreadyInstalled ? (
        <p className="text-sm text-ink-muted">이미 앱으로 쓰고 있어요.</p>
      ) : mode ? (
        <>
          <p className="text-sm text-ink-muted">홈 화면에 아이콘을 만들어 주소창 없이 앱처럼 열 수 있어요.</p>
          <Button onClick={start} className="mt-4">
            <Icon name="download" size={18} />
            앱으로 설치하기
          </Button>
        </>
      ) : (
        <p className="text-sm text-ink-muted">
          이 브라우저에서는 설치할 수 없어요. 컴퓨터는 크롬·엣지, 휴대폰은 이 주소를 열어 둔 브라우저 메뉴에서 설치할 수 있어요.
        </p>
      )}
      {guideDialog}
    </Card>
  )
}

type PasswordField = 'currentPassword' | 'newPassword' | 'confirm'
const EMPTY_PASSWORDS: Record<PasswordField, string> = { currentPassword: '', newPassword: '', confirm: '' }

function PasswordSection() {
  const user = useAuthStore((s) => s.user)
  if (user && !user.hasPassword) {
    return user.email ? <CreatePasswordSection /> : null
  }
  return <ChangePasswordSection />
}

/** 간편 로그인 전용 계정의 비밀번호 만들기 → 이메일 + 비밀번호로도 로그인할 수 있게 된다 */
function CreatePasswordSection() {
  const queryClient = useQueryClient()
  const [form, setForm] = useState({ newPassword: '', confirm: '' })
  const [errors, setErrors] = useState<{ newPassword?: string; confirm?: string }>({})

  const create = useMutation({
    mutationFn: usersApi.createPassword,
    onSuccess: (auth) => {
      applySession(auth)
      void queryClient.invalidateQueries({ queryKey: LOGIN_METHODS_KEY })
    },
    onError: (e) => setErrors(toApiError(e).fieldErrorMap),
  })

  const onSubmit = (event: FormEvent) => {
    event.preventDefault()
    const next = compactErrors({
      newPassword: validatePassword(form.newPassword),
      confirm: form.newPassword !== form.confirm ? '비밀번호가 일치하지 않습니다.' : undefined,
    })
    setErrors(next)
    if (Object.keys(next).length === 0) create.mutate({ newPassword: form.newPassword })
  }

  const serverError = create.isError && toApiError(create.error).fieldErrors.length === 0 ? toApiError(create.error).message : null

  return (
    <Card title="비밀번호 만들기">
      <form noValidate onSubmit={onSubmit} className="space-y-4">
        <p className="text-sm text-ink-muted">간편 로그인으로 가입한 계정이에요. 비밀번호를 만들면 이메일로도 로그인할 수 있어요.</p>
        {serverError && <FormAlert>{serverError}</FormAlert>}
        <TextField
          label="새 비밀번호"
          type="password"
          autoComplete="new-password"
          maxLength={64}
          value={form.newPassword}
          onChange={(e) => {
            setForm((f) => ({ ...f, newPassword: e.target.value }))
            setErrors((er) => ({ ...er, newPassword: undefined }))
          }}
          error={errors.newPassword}
          hint={PASSWORD_HINT}
        />
        <TextField
          label="새 비밀번호 확인"
          type="password"
          autoComplete="new-password"
          maxLength={64}
          value={form.confirm}
          onChange={(e) => {
            setForm((f) => ({ ...f, confirm: e.target.value }))
            setErrors((er) => ({ ...er, confirm: undefined }))
          }}
          error={errors.confirm}
        />
        <Button type="submit" disabled={create.isPending}>
          {create.isPending ? '만드는 중…' : '비밀번호 만들기'}
        </Button>
      </form>
    </Card>
  )
}

function ChangePasswordSection() {
  const [form, setForm] = useState(EMPTY_PASSWORDS)
  const [errors, setErrors] = useState<Partial<Record<PasswordField, string>>>({})

  const change = useMutation({
    mutationFn: usersApi.changePassword,
    onSuccess: (auth) => {
      applySession(auth)
      setForm(EMPTY_PASSWORDS)
    },
    onError: (e) => {
      const error = toApiError(e)
      if (error.code === 'PASSWORD_MISMATCH') setErrors({ currentPassword: error.message })
      else if (error.code === 'SAME_AS_CURRENT_PASSWORD') setErrors({ newPassword: error.message })
      else setErrors(error.fieldErrorMap)
    },
  })

  const update = (field: PasswordField) => (value: string) => {
    setForm((f) => ({ ...f, [field]: value }))
    setErrors((e) => ({ ...e, [field]: undefined }))
    change.reset()
  }

  const onSubmit = (event: FormEvent) => {
    event.preventDefault()
    const next = compactErrors({
      currentPassword: form.currentPassword ? undefined : '현재 비밀번호를 입력해 주세요.',
      newPassword: validatePassword(form.newPassword),
      confirm: form.newPassword !== form.confirm ? '새 비밀번호가 일치하지 않습니다.' : undefined,
    })
    setErrors(next)
    if (Object.keys(next).length === 0) {
      change.mutate({ currentPassword: form.currentPassword, newPassword: form.newPassword })
    }
  }

  return (
    <Card title="비밀번호 변경">
      <form noValidate onSubmit={onSubmit} className="space-y-4">
        {change.isSuccess && <FormAlert tone="info">비밀번호를 변경했어요. 다른 기기에서는 로그아웃됩니다.</FormAlert>}
        <TextField
          label="현재 비밀번호"
          type="password"
          autoComplete="current-password"
          value={form.currentPassword}
          onChange={(e) => update('currentPassword')(e.target.value)}
          error={errors.currentPassword}
        />
        <TextField
          label="새 비밀번호"
          type="password"
          autoComplete="new-password"
          maxLength={64}
          value={form.newPassword}
          onChange={(e) => update('newPassword')(e.target.value)}
          error={errors.newPassword}
          hint={PASSWORD_HINT}
        />
        <TextField
          label="새 비밀번호 확인"
          type="password"
          autoComplete="new-password"
          maxLength={64}
          value={form.confirm}
          onChange={(e) => update('confirm')(e.target.value)}
          error={errors.confirm}
        />
        <Button type="submit" disabled={change.isPending}>
          {change.isPending ? '변경 중…' : '비밀번호 변경'}
        </Button>
      </form>
    </Card>
  )
}

function AccountSection() {
  const needsPassword = useAuthStore((s) => s.user?.hasPassword ?? true)
  const navigate = useNavigate()
  const logout = useLogout()
  const [withdrawOpen, setWithdrawOpen] = useState(false)
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string>()

  const withdraw = useMutation({
    mutationFn: usersApi.withdraw,
    onSuccess: () => {
      navigate('/login', { replace: true, state: { notice: '회원 탈퇴가 완료되었습니다. 이용해 주셔서 감사합니다.' } })
      clearSession()
    },
    onError: (e) => {
      const apiError = toApiError(e)
      if (apiError.code === 'PASSWORD_MISMATCH') setError(apiError.message)
    },
  })

  const blockedMessage =
    withdraw.isError && toApiError(withdraw.error).code !== 'PASSWORD_MISMATCH' ? toApiError(withdraw.error).message : null

  const onWithdraw = (event: FormEvent) => {
    event.preventDefault()
    if (!needsPassword) {
      withdraw.mutate({})
      return
    }
    if (!password) {
      setError('비밀번호를 입력해 주세요.')
      return
    }
    withdraw.mutate({ password })
  }

  return (
    <Card title="계정" className="lg:col-span-2">
      <div className="flex flex-wrap gap-3">
        <Button variant="secondary" onClick={() => logout.mutate()} disabled={logout.isPending}>
          로그아웃
        </Button>
        {!withdrawOpen && (
          <Button variant="ghost" onClick={() => setWithdrawOpen(true)}>
            회원 탈퇴
          </Button>
        )}
      </div>

      {withdrawOpen && (
        <form noValidate onSubmit={onWithdraw} className="mt-5 space-y-4 border-t border-line pt-5">
          <div className="text-sm text-ink-muted">
            <p className="font-semibold text-ink">회원 탈퇴</p>
            <ul className="mt-2 list-disc space-y-1 pl-5">
              <li>개인 가계부와 혼자 쓰던 공유 가계부는 삭제됩니다.</li>
              <li>다른 구성원이 있는 공유 가계부에서는 나가게 되며, 함께 기록한 내역은 남습니다.</li>
              <li>관리자가 나뿐인 공유 가계부가 있으면 먼저 다른 구성원에게 관리자 권한을 넘겨야 합니다.</li>
            </ul>
          </div>
          {blockedMessage && <FormAlert>{blockedMessage}</FormAlert>}
          {needsPassword ? (
            <TextField
              label="비밀번호 확인"
              type="password"
              autoComplete="current-password"
              value={password}
              onChange={(e) => {
                setPassword(e.target.value)
                setError(undefined)
              }}
              error={error}
            />
          ) : (
            <p className="text-sm text-ink-muted">연결된 간편 로그인도 함께 해제돼요. 탈퇴하면 되돌릴 수 없어요.</p>
          )}
          <div className="flex flex-wrap gap-3">
            <Button type="submit" variant="danger" disabled={withdraw.isPending}>
              {withdraw.isPending ? '처리 중…' : '탈퇴하기'}
            </Button>
            <Button variant="ghost" onClick={() => setWithdrawOpen(false)}>
              취소
            </Button>
          </div>
        </form>
      )}
    </Card>
  )
}
