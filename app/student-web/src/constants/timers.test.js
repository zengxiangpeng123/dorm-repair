import { describe, expect, it } from 'vitest'
import { parseAt, timersOf } from './timers.js'

describe('student verification timer', () => {
  const order = {
    status: 'VERIFYING',
    finishAt: '2026-12-04 10:00:00',
    verifyDueAt: '2026-12-14 12:00:00'
  }

  it('suspends the countdown while a rework review is pending', () => {
    expect(timersOf({ ...order, verifyPaused: true }).t1).toBeNull()
  })

  it('uses the restarted deadline supplied by the server', () => {
    expect(timersOf(order).t1.deadline).toBe(parseAt(order.verifyDueAt))
  })
})
