import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { resolve } from 'node:path'

const root = fileURLToPath(new URL('../', import.meta.url))
function git(cwd, args, input) {
  return execFileSync('git', ['--no-pager', '--literal-pathspecs', ...args], {
    cwd, input, encoding: 'utf8', maxBuffer: 16 * 1024 * 1024, stdio: ['pipe', 'pipe', 'inherit']
  })
}

const local = (...args) => git(root, args).trim()
const allowed = /^(server\/src\/(main|test)\/java\/.+\.java|server\/src\/main\/resources\/mapper\/.+\.xml|miniapp\/src\/.+\.(vue|js|scss|css)|miniapp\/src\/pages\.json|sql\/\d+_[\w-]+\.sql)$/
const sensitive = /wx[a-f\d]{16}\b|(?:192\.168|10\.\d{1,3}|172\.(?:1[6-9]|2\d|3[01]))\.\d+\.\d+|https?:\/\/|-----BEGIN .*PRIVATE KEY|(?:password|secret|api[_-]?key)\s*['"]?\s*[:=]\s*['"][^'"]+/i

function main([action = 'list', revision, ...files]) {
  if (!['list', 'preview', 'apply', 'mark'].includes(action)) {
    throw new Error('用法见 docs/sync.md')
  }
  const source = resolve(root, local('config', '--local', '--get', 'sync.source'))
  const upstream = (...args) => git(source, args)
  const base = local('config', '--local', '--get', 'sync.reviewed')
  if (!/^[a-f0-9]{40,64}$/.test(base)) throw new Error('请先配置完整的 sync.reviewed 提交号')
  if (action === 'list') {
    upstream('merge-base', '--is-ancestor', base, 'HEAD')
    console.log(upstream('log', '--oneline', '--reverse', '--first-parent', base + '..HEAD').trim() || '没有待审阅的提交')
    return
  }
  if (!/^[a-f0-9]{7,64}$/i.test(revision || '')) throw new Error('请指定 7 位以上的提交号')
  const id = upstream('rev-parse', '--verify', revision + '^{commit}').trim()
  upstream('merge-base', '--is-ancestor', base, id)
  upstream('merge-base', '--is-ancestor', id, 'HEAD')
  if (action !== 'preview' && local('status', '--porcelain')) {
    throw new Error('请先提交或储藏工作区改动（git stash -u）')
  }
  if (action === 'mark') {
    local('config', '--local', 'sync.reviewed', id)
    console.log('已更新本地审阅进度')
    return
  }

  // 合并提交按第一父提交计算。只读源仓库，不引入其对象、作者信息和提交历史。
  const diff = ['diff', '--no-ext-diff', '--no-textconv', '--no-renames', id + '^1', id]
  const changed = upstream(...diff, '--name-only', '-z', '--').split('\0').filter(Boolean)
  const selected = changed.filter(p => allowed.test(p) && (!files.length || files.includes(p)))
  for (const p of changed) {
    if (!selected.includes(p)) console.log('未选入（如有依赖请手工移植）', p)
  }
  if (files.some(p => !selected.includes(p))) throw new Error('指定路径未变更或不在允许范围内')
  if (!selected.length) return console.log('没有可移植的源码变更')
  const patch = upstream(...diff, '--', ...selected)
  if (/^Binary files |^.*mode (?:120000|160000)/m.test(patch)) throw new Error('二进制文件、链接或子模块需手工检查')
  if (patch.split('\n').some(line => line.startsWith('+') && sensitive.test(line))) {
    throw new Error('新增内容包含地址或疑似凭据，请在源仓库检查并手工移植相关文件')
  }
  if (action === 'preview') return process.stdout.write(patch)
  git(root, ['apply', '--check', '--whitespace=error', '-'], patch)
  git(root, ['apply', '--whitespace=error', '-'], patch)
  console.log('仅更新工作区。请用 git status 和 git diff 审核，并检查新增文件。')
}

try {
  main(process.argv.slice(2))
} catch (error) {
  console.error(error.message)
  process.exitCode = 1
}
