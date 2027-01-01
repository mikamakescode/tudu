export type Route =
  | { name: 'today'; date?: string }
  | { name: 'evening' }
  | { name: 'week'; start?: string }
  | { name: 'calendar'; view?: 'day' | 'week' | 'month' | 'year' | 'agenda'; date?: string }
  | { name: 'projects' }
  | { name: 'project'; id: number }
  | { name: 'label'; id: number }
  | { name: 'settings'; section?: string }
  | { name: 'plants' }
  | { name: 'plant'; id: number }
  | { name: 'prepare' }
  | { name: 'cleaning' }
  | { name: 'organizer'; id?: number; overhaul?: boolean }
  | { name: 'kitchen' }
  | { name: 'goals' }
  | { name: 'goal'; id: number }
  | { name: 'habits'; id?: number; sit?: boolean }
  | { name: 'workouts'; uid?: string }
  | { name: 'gather' }
  | { name: 'gathering'; id: number }
  | { name: 'wishes' }
  | { name: 'wishlist'; id: number }
  | { name: 'sharedwishlist'; id: number }
  | { name: 'chat'; id?: number }
  | { name: 'boards'; board?: number; topic?: number }
  | { name: 'journal'; date?: string }
  | { name: 'notes'; uid?: string }

function parseHash(): Route {
  const parts = location.hash.replace(/^#\/?/, '').split('?')[0].split('/')
  switch (parts[0]) {
    case 'evening':
      return { name: 'evening' }
    case 'week':
      return { name: 'week', start: parts[1] || undefined }
    case 'calendar':
      if (['day', 'week', 'month', 'year', 'agenda'].includes(parts[1]))
        return { name: 'calendar', view: parts[1] as 'day', date: parts[2] || undefined }
      return { name: 'calendar', date: parts[1] || undefined } // older links: #/calendar/<monday>
    case 'projects':
      return parts[1] ? { name: 'project', id: Number(parts[1]) } : { name: 'projects' }
    case 'labels':
      return parts[1] ? { name: 'label', id: Number(parts[1]) } : { name: 'projects' }
    case 'plants':
      return parts[1] ? { name: 'plant', id: Number(parts[1]) } : { name: 'plants' }
    case 'cleaning':
      return { name: 'cleaning' }
    case 'organizer':
      return { name: 'organizer', id: Number(parts[1]) || undefined, overhaul: parts[1] === 'overhaul' }
    case 'kitchen':
      return { name: 'kitchen' }
    case 'prepare':
      return { name: 'prepare' }
    case 'goals':
      return parts[1] ? { name: 'goal', id: Number(parts[1]) } : { name: 'goals' }
    case 'habits':
      return { name: 'habits', id: Number(parts[1]) || undefined }
    // From a reminder: the Start page of a timed habit, over its page.
    case 'sit':
      return { name: 'habits', id: Number(parts[1]) || undefined, sit: true }
    case 'workouts':
      return { name: 'workouts', uid: parts[1] || undefined }
    case 'gather':
      return parts[1] ? { name: 'gathering', id: Number(parts[1]) } : { name: 'gather' }
    case 'wishes':
      if (parts[1] === 'shared' && parts[2]) return { name: 'sharedwishlist', id: Number(parts[2]) }
      return parts[1] ? { name: 'wishlist', id: Number(parts[1]) } : { name: 'wishes' }
    case 'chat':
      return { name: 'chat', id: Number(parts[1]) || undefined }
    case 'boards':
      return { name: 'boards', board: Number(parts[1]) || undefined, topic: Number(parts[2]) || undefined }
    case 'journal':
      return { name: 'journal', date: /^\d{4}-\d{2}-\d{2}$/.test(parts[1] ?? '') ? parts[1] : undefined }
    case 'notes':
      return { name: 'notes', uid: parts[1] ? decodeURIComponent(parts[1]) : undefined }
    case 'settings':
      return { name: 'settings', section: parts[1] || undefined }
    case 'today':
      return { name: 'today', date: /^\d{4}-\d{2}-\d{2}$/.test(parts[1] ?? '') ? parts[1] : undefined }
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
