import { mount } from 'svelte'
import '@fontsource-variable/inter'
import '@fontsource-variable/fraunces'
import '@fontsource/caveat/600.css'
import '@fontsource/im-fell-english/400.css'
import '@fontsource/im-fell-english/400-italic.css'
import '@fontsource-variable/eb-garamond'
import '@fontsource-variable/eb-garamond/wght-italic.css'
import '@fontsource/la-belle-aurore'
import '@fontsource-variable/grenze-gotisch'
import '@fontsource/almendra/400.css'
import '@fontsource/almendra/700.css'
import '@fontsource/almendra/400-italic.css'
import '@fontsource/uncial-antiqua'
import './app.css'
import App from './App.svelte'
import { theme } from './lib/theme.svelte'

theme.apply()

const app = mount(App, { target: document.getElementById('app')! })

if ('serviceWorker' in navigator && import.meta.env.PROD) {
  navigator.serviceWorker.register('./sw.js').catch(() => {})
}

export default app
