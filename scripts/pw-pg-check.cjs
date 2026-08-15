const { Client } = require('e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/node_modules/pg')
async function main() {
  const c = new Client({ host: '127.0.0.1', user: 'postgres', password: '123456', database: 'novel_generator' })
  await c.connect()
  const r = await c.query("SELECT id, status, error_message, version, word_count, LENGTH(content) as clen FROM novel_chapter WHERE id = 2087981978122240001")
  console.log('DB row:', JSON.stringify(r.rows[0], null, 2))
  await c.end()
}
main()
