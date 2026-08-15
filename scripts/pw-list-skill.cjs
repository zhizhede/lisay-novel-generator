async function main() {
  const lr = await fetch('http://127.0.0.1:8080/api/auth/login', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'test1', password: '123456' })
  })
  const t = (await lr.json()).data.token

  const r = await fetch('http://127.0.0.1:8080/api/client/ai/skill/codes', {
    headers: { 'Authorization': 'Bearer ' + t }
  })
  const codes = (await r.json()).data || []
  codes.forEach(s => console.log(s.code))
  console.log('TOTAL:', codes.length)
  console.log('has novel.chapter-gen.v1:', codes.some(s => s.code === 'novel.chapter-gen.v1'))
}
main()

