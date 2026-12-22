import { fromServer, toServer } from '../lib/myEmoji'

export const token = location.pathname.split('/').filter(Boolean).at(-1) ?? ''

/**
 * The visitor's key for this page, which lets them change their own answers. It comes from the
 * server when they first answer, or after the # in a link that was made for them.
 */
const KEY = `tudu-open.${token}`
let key = ''
try {
  key = localStorage.getItem(KEY) ?? ''
} catch {
  /* storage unavailable */
}
if (location.hash.length > 1) setKey(decodeURIComponent(location.hash.slice(1)))

export function setKey(value: string) {
  key = value
  try {
    localStorage.setItem(KEY, value)
  } catch {
    /* storage unavailable: the key lasts until the page is closed */
  }
}

export class CallError extends Error {
  constructor(
    message: string,
    public status: number,
  ) {
    super(message)
  }
}

/** Calls /api/open/<token><path>. */
export async function call<T>(method: string, path = '', body?: unknown): Promise<T> {
  const headers: Record<string, string> = {}
  if (key) headers['X-Open-Key'] = key
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  let res: Response
  try {
    res = await fetch(new URL(`../api/open/${token}${path}`, location.href), {
      method,
      headers,
      body: body === undefined ? undefined : toServer(JSON.stringify(body)),
    })
  } catch {
    throw new Error("Can't reach the server. Check your connection and try again.")
  }
  const text = await res.text()
  if (!res.ok) {
    let detail = 'Something went wrong. Try again in a moment.'
    try {
      const d = JSON.parse(text).detail
      if (typeof d === 'string') detail = d
      else if (typeof d?.[0]?.msg === 'string') detail = d[0].msg.replace(/^Value error, /, '')
    } catch {
      /* not JSON */
    }
    throw new CallError(detail, res.status)
  }
  return JSON.parse(fromServer(text)) as T
}
