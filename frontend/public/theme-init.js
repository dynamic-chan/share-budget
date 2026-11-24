// 테마를 화면을 그리기 전에 적용해 새로고침 시 깜빡임을 막는다 (lib/theme.ts 와 같은 키).
// 보안 헤더(CSP)가 인라인 스크립트를 막으므로 index.html 안이 아니라 파일로 둔다
try {
  var t = localStorage.getItem('shared-ledger:theme')
  if (t === 'LIGHT') document.documentElement.dataset.theme = 'light'
  if (t === 'DARK') document.documentElement.dataset.theme = 'dark'
} catch (e) {}
