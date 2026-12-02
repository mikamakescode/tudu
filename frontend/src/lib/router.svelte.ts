export type Route =
  | { name: 'inbox' }
  | { name: 'today' }
  | { name: 'week'; start?: string }
  | { name: 'calendar'; start?: string }
  | { name: 'projects' }
  | { name: 'project'; id: number }
  | { name: 'label'; id: number }
  | { name: 'settings' }

function parseHash(): Route {
  const parts = location.hash.replace(/^#\/?/, '').split('?')[0].split('/')
  switch (parts[0]) {
    case 'inbox':
      return { name: 'inbox' }
    case 'week':
      return { name: 'week', start: parts[1] || undefined }
    case 'calendar':
      return { name: 'calendar', start: parts[1] || undefined }
    case 'projects':
      return parts[1] ? { name: 'project', id: Number(parts[1]) } : { name: 'projects' }
    case 'labels':
      return parts[1] ? { name: 'label', id: Number(parts[1]) } : { name: 'projects' }
    case 'settings':
      return { name: 'settings' }
    default:
      return { name: 'today' }
  }
}

class Router {
  route = $state<Route>(parseHash())
  constructor() {
    window.addEventListener('hashchange', () => (this.route = parseHash()))
  }
}

export const router = new Router()

export function go(hash: string) {
  location.hash = hash
}
