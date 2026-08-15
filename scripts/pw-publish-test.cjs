// 验证 P0 新增 publish/unpublish endpoint（纯 API 测试,不走 UI）
const fs = require('fs')

async function main() {
  const baseURL = 'http://127.0.0.1:8080'

  // 1. 登录 test1
  const loginResp = await fetch(baseURL + '/api/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'test1', password: '123456' })
  })
  const loginBody = await loginResp.json()
  const token = loginBody.data.token
  const userId = loginBody.data.userId
  console.log('[1] LOGIN OK userId=' + userId + ' token.len=' + token.length)

  // 2. 拿项目
  const projResp = await fetch(baseURL + '/api/client/novel/my-projects?pageNum=1&pageSize=10', {
    headers: { 'Authorization': 'Bearer ' + token }
  })
  const projBody = await projResp.json()
  const projects = projBody?.data?.list || projBody?.data?.records || projBody?.data || []
  console.log('[2] PROJECT count=' + projects.length)
  if (!projects.length) throw new Error('no projects')
  const pid = String(projects[0].id)

  // 3. 拿章节
  const chapResp = await fetch(baseURL + '/api/client/novel/my-chapters?projectId=' + pid + '&pageNum=1&pageSize=10', {
    headers: { 'Authorization': 'Bearer ' + token }
  })
  const chapBody = await chapResp.json()
  const chapters = chapBody?.data?.list || chapBody?.data?.records || chapBody?.data || []
  console.log('[3] CHAPTER count=' + chapters.length)
  chapters.forEach(c => console.log('    chapterNo=' + c.chapterNo + ' id=' + c.id + ' status=' + c.status + ' wordCount=' + c.wordCount))

  // 4. 找一个 status=2 的章节（已生成）测试 publish
  const publishable = chapters.find(c => c.status === 2)
  if (!publishable) {
    console.log('[4] SKIP: no chapter with status=2')
    return
  }
  console.log('[4] publishable chapter id=' + publishable.id + ' chapterNo=' + publishable.chapterNo)

  // 5. publish
  console.log('[5] POST /my-chapters/' + publishable.id + '/publish')
  const pubResp = await fetch(baseURL + '/api/client/novel/my-chapters/' + publishable.id + '/publish', {
    method: 'POST',
    headers: { 'Authorization': 'Bearer ' + token, 'Content-Type': 'application/json' },
    body: '{}'
  })
  const pubBody = await pubResp.json()
  console.log('    status=' + pubResp.status + ' body=' + JSON.stringify(pubBody))

  if (pubBody.code !== 0) {
    console.error('    FAIL publish:', pubBody.message)
    process.exit(1)
  }

  // 6. 验证状态机: chapter.status 应该 = 4
  const vResp = await fetch(baseURL + '/api/client/novel/my-chapters?projectId=' + pid + '&pageNum=1&pageSize=10', {
    headers: { 'Authorization': 'Bearer ' + token }
  })
  const vBody = await vResp.json()
  const vChap = (vBody?.data?.list || vBody?.data?.records || vBody?.data || []).find(c => String(c.id) === String(publishable.id))
  console.log('[6] VERIFY chapter id=' + vChap?.id + ' status=' + vChap?.status + ' (expected 4=已发布)')
  if (vChap?.status !== 4) {
    console.error('    FAIL: status mismatch!')
    process.exit(2)
  }

  // 7. unpublish
  console.log('[7] POST /my-chapters/' + publishable.id + '/unpublish')
  const unResp = await fetch(baseURL + '/api/client/novel/my-chapters/' + publishable.id + '/unpublish', {
    method: 'POST',
    headers: { 'Authorization': 'Bearer ' + token, 'Content-Type': 'application/json' },
    body: '{}'
  })
  const unBody = await unResp.json()
  console.log('    status=' + unResp.status + ' body=' + JSON.stringify(unBody))
  if (unBody.code !== 0) {
    console.error('    FAIL unpublish:', unBody.message)
    process.exit(3)
  }

  // 8. 验证
  const v2Resp = await fetch(baseURL + '/api/client/novel/my-chapters?projectId=' + pid + '&pageNum=1&pageSize=10', {
    headers: { 'Authorization': 'Bearer ' + token }
  })
  const v2Body = await v2Resp.json()
  const v2List = v2Body?.data?.list || v2Body?.data?.records || v2Body?.data || []
  console.log('[8] list returned:', v2List.length, 'items; ids:', v2List.map(c => `${c.chapterNo}=${c.status}`).join(' '))
  const v2Chap = v2List.find(c => String(c.id) === String(publishable.id))
  console.log('[8] VERIFY chapter id=' + v2Chap?.id + ' status=' + v2Chap?.status + ' (expected 3=已校对)')
  if (v2Chap?.status !== 3) {
    console.error('    FAIL: status mismatch!')
    process.exit(4)
  }

  console.log('\n✅ ALL PUBLISH/UNPUBLISH E2E OK')
}

main().catch(e => {
  console.error('FATAL', e.message, e.stack)
  process.exit(99)
})
