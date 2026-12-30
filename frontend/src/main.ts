/** The language comes first, so that every text in the app is made in it. Then the app itself. */
import { loadLanguage } from './lib/i18n'

loadLanguage().then(() => import('./app-main'))
