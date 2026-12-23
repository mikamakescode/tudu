import { getServer } from './api'

/** The whole address of a page without an account, from the `url` the server gives (see docs/guest-site.md). */
export function openUrl(url: string): string {
  if (!url.startsWith('/')) return url
  return (getServer().replace(/\/+$/, '') || new URL('.', location.href.split('#')[0]).href.replace(/\/+$/, '')) + url
}
