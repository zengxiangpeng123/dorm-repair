import { expect, it } from 'vitest'
import { taskActions } from './taskActions'

it.each([
  ['ASSIGNED', 'A', null, true, false],
  ['ASSIGNED', 'A', '2026-12-22 10:00', false, false],
  ['ASSIGNED', 'B', null, false, false],
  ['REPAIRING', 'A', null, false, true],
  ['REPAIRING', 'B', null, false, false],
  ['PARTS', 'A', null, false, false],
  ['VERIFYING', 'A', null, false, false]
])('%s assigned to %s, arrival %s', (status, workerId, arriveAt, arrive, finish) => {
  expect(taskActions({ status, workerId, arriveAt }, 'A')).toEqual({ arrive, finish })
})
it('requires a signed-in worker and an order', () => {
  expect(taskActions(null, null)).toEqual({ arrive: false, finish: false })
})
