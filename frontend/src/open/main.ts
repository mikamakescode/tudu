/** The pages people can open without an account, at /open/<token>. A small app of its own: it knows nothing of the rest of TUDU. */
import { mount } from 'svelte'
import '@fontsource-variable/inter'
import '@fontsource-variable/fraunces'
import '@fontsource/caveat/600.css'
import '../my-emoji-font.css'
import '../app.css'
import Open from './Open.svelte'

export default mount(Open, { target: document.getElementById('app')! })
