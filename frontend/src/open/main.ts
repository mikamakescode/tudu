/** The language comes first, so that every text on the page is made in it. Then the page itself. */
import { loadLanguage } from '../lib/i18n'

loadLanguage().then(() => import('./open-main'))
