export function taskActions (order, workerId) {
  const mine = !!workerId && order?.workerId === workerId
  return {
    arrive: mine && order.status === 'ASSIGNED' && !order.arriveAt,
    finish: mine && order.status === 'REPAIRING'
  }
}
