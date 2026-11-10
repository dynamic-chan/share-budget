// E2E 전체 실행: API 시나리오 → 화면 점검. 하나라도 실패하면 종료 코드 1
// 실행: node e2e/run.mjs
import { spawnSync } from 'node:child_process'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const steps = [['API 시나리오', 'api-scenario.mjs'], ['화면 점검', 'ui-smoke.mjs']]
const results = []

for (const [name, file] of steps) {
  console.log(`\n################ ${name} ################`)
  const { status } = spawnSync(process.execPath, [join(here, file)], { stdio: 'inherit', env: process.env })
  results.push([name, status])
  if (status === 2) break // 서버 미실행·브라우저 없음 등 환경 문제는 이어서 돌려도 의미 없음
}

console.log('\n================ 결과 ================')
for (const [name, status] of results) console.log(`${status === 0 ? 'PASS' : 'FAIL'}  ${name}`)
process.exitCode = results.length === steps.length && results.every(([, s]) => s === 0) ? 0 : 1
