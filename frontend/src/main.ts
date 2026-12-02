import { mount } from 'svelte'
import '@fontsource-variable/inter'
import '@fontsource-variable/fraunces'
import '@fontsource/caveat/600.css'
import './app.css'
import App from './App.svelte'
import { theme } from './lib/theme.svelte'

theme.apply()

const app = mount(App, { target: document.getElementById('app')! })

if ('serviceWorker' in navigator && import.meta.env.PROD) {
  navigator.serviceWorker.register('./sw.js').catch(() => {})
}

export default app
