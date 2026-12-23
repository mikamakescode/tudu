import { mount } from 'svelte'
import '@fontsource-variable/inter'
import '@fontsource-variable/fraunces'
import '@fontsource/caveat/600.css'
import '@fontsource/im-fell-english/400.css'
import '@fontsource/im-fell-english/400-italic.css'
import '@fontsource-variable/eb-garamond'
import '@fontsource-variable/eb-garamond/wght-italic.css'
import '@fontsource/la-belle-aurore'
import './my-emoji-font.css'
import './app.css'
import './pictures.css'
import App from './App.svelte'
import { copyAsText } from './lib/myEmoji'
import { theme } from './lib/theme.svelte'

theme.apply()
document.addEventListener('copy', copyAsText)
document.addEventListener('cut', copyAsText)

const app = mount(App, { target: document.getElementById('app')! })

if ('serviceWorker' in navigator && import.meta.env.PROD) {
  navigator.serviceWorker.register('./sw.js').catch(() => {})
}

export default app
