import JSEncrypt from 'jsencrypt'

/** 缓存：是否启用 RSA + 公钥 */
let cached: { encryptEnabled: boolean; publicKey: string | null } | null = null

/**
 * 拉取后端的 password 配置（白名单接口，无需 token）
 * <p>
 * GET /api/public/password-config → { encryptEnabled, publicKey }
 */
export async function fetchPasswordConfig(): Promise<{
  encryptEnabled: boolean
  publicKey: string | null
}> {
  if (cached) return cached
  const resp = await fetch('/admin-api/public/password-config')
  const json = await resp.json()
  cached = {
    encryptEnabled: !!json.data?.encryptEnabled,
    publicKey: json.data?.publicKey ?? null,
  }
  return cached
}

/** 重置缓存（登出时调用，避免用户切换影响） */
export function clearPasswordConfigCache() {
  cached = null
}

/**
 * 处理登录/表单的 password 字段：
 * <ul>
 *   <li>encryptEnabled=false → 原样返回（明文传输）</li>
 *   <li>encryptEnabled=true → 用公钥 RSA 加密，返回 base64 字符串</li>
 * </ul>
 */
export async function encryptPassword(plain: string): Promise<string> {
  if (!plain) return plain
  const { encryptEnabled, publicKey } = await fetchPasswordConfig()
  if (!encryptEnabled || !publicKey) return plain
  const enc = new JSEncrypt()
  enc.setPublicKey(publicKey)
  return enc.encrypt(plain) ?? plain
}
