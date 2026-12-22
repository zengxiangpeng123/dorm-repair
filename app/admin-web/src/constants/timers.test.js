import { expect, it } from 'vitest'
import { timersOf, parseAt } from './timers'

const order = { status: 'VERIFYING', finishAt: '2026-12-22 10:00' }
it.each([{ verifyPaused: true }, { reworkReview: { status: 'PENDING' } }])('pauses verification for %j', pause => {
  expect(timersOf({ ...order, ...pause }).t1).toBeNull()
})
it('respects the adjusted deadline after review', () => {
  const verifyDueAt = '2026-12-31 08:00'
  expect(timersOf({ ...order, verifyDueAt }).t1.deadline).toBe(parseAt(verifyDueAt))
})
it('starts only the archive timer after sign-off', () => {
  const result = timersOf({ ...order, status: 'DONE', signAt: order.finishAt }, { archiveDays: 3 })
  expect(result.t1).toBeNull()
  expect(result.t2.total).toBe(3 * 86400000)
})
