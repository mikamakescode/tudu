/** Whether emoji pop up while you type. Saved on this device. */
const KEY = 'tudu-emoji-suggest'

function load(): boolean {
  try {
    return localStorage.getItem(KEY) !== 'off'
  } catch {
    return true
  }
}

class EmojiSuggest {
  on = $state(load())

  set(on: boolean) {
    this.on = on
    try {
      localStorage.setItem(KEY, on ? 'on' : 'off')
    } catch {
      /* storage unavailable: lasts until the page is closed */
    }
  }
}

export const emojiSuggest = new EmojiSuggest()
