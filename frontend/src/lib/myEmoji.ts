import list from './my-emoji.json'

/** M's own painted emoji, made by scripts/my_emoji.py. A project or goal
 *  stores one as "my:<id>"; the picture is my-emoji/<id>.webp. */
export interface MyEmoji {
  id: string
  name: string
}

export const MY_EMOJI: MyEmoji[] = (list as { emoji: MyEmoji[] }).emoji
const byId = new Map(MY_EMOJI.map((e) => [e.id, e]))

/** The picture for an icon value, or null when it's an ordinary emoji. */
export function myEmojiUrl(icon: string | null | undefined): string | null {
  if (!icon?.startsWith('my:')) return null
  return `./my-emoji/${icon.slice(3)}.webp`
}

export function myEmojiName(icon: string): string {
  return byId.get(icon.slice(3))?.name ?? icon.slice(3).replace(/_/g, ' ')
}

/** An icon as plain text, for places that can only show text (like a
 *  drop-down list): own emoji have none. */
export function iconText(icon: string | null | undefined): string {
  return icon && !icon.startsWith('my:') ? icon : ''
}
