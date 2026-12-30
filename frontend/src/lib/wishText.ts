/** Small texts that the Wishes tab and the page guests open both show. */

import { locale } from './i18n'

export function shopOf(url: string): string {
  try {
    return new URL(url).hostname.replace(/^www\./, '')
  } catch {
    return ''
  }
}

/** Lets a link be opened only if it is an ordinary web address. */
export const safeUrl = (url: string) => (/^https?:\/\//i.test(url) ? url : '')

export const priceText = (w: { price: number | null; currency: string }) =>
  w.price == null ? '' : `${w.price.toLocaleString(locale(), { maximumFractionDigits: 2 })}${w.currency ? ` ${w.currency}` : ''}`
