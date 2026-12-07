package com.zxp.dormrepair.dto;

import com.zxp.dormrepair.domain.Actor;
import com.zxp.dormrepair.domain.WorkOrder;
import com.zxp.dormrepair.statemachine.ActorType;
import com.zxp.dormrepair.statemachine.OrderEvent;
import com.zxp.dormrepair.statemachine.OrderStatus;
import com.zxp.dormrepair.statemachine.TransitionTable;
import java.util.ArrayList;
import java.util.List;

public record OrderSummaryView(
        String no, int version, String status, String statusLabel,
        String building, int floor, String room, String location, String desc, String window,
        String category, String level, String workerId, String workerName, String createdAt,
        String waitingReason, String nextAt, List<String> availableActions) {

    public static OrderSummaryView of(WorkOrder order, Actor actor) {
        OrderStatus status = order.getStatus();
        String waitingReason = switch (status) {
            case PENDING -> "AWAITING_ASSIGNMENT";
            case PARTS -> "AWAITING_PARTS";
            default -> null;
        };
        String nextAt = switch (status) {
            case PARTS -> order.getPartsEta();
            case VERIFYING -> order.getVerifyDueAt();
            case DONE -> order.getArchiveDueAt();
            default -> null;
        };
        return new OrderSummaryView(order.getNo(), order.getVersion(), status.name(), status.label(),
                order.getBuilding(), order.getFloor(), order.getRoom(), order.location(),
                order.getDescription(), order.getVisitWindow(), order.getCategory(), order.getLevel(),
                order.getWorkerId(), order.getWorkerName(), order.getCreatedAt(), waitingReason, nextAt, actions(status, actor, false, false));
    }
    static List<String> actions(OrderStatus status, Actor actor, boolean verifyPaused, boolean cancelRequested) {
        if (actor == null) {
            return null;
        }
        var actions = new ArrayList<>(TransitionTable.rowOf(status).keySet().stream()
                .filter(event -> TransitionTable.triggerOf(event).contains(actor.type()))
                .filter(event -> event != OrderEvent.REJECT)
                .filter(event -> event != OrderEvent.ADMIN_CANCEL || cancelRequested)
                .map(Enum::name)
                .toList());
        if (actor.type() == ActorType.STUDENT) {
            if (status == OrderStatus.VERIFYING && !verifyPaused) {
                actions.add("REWORK_REQUEST");
            } else if (status == OrderStatus.REPAIRING && !cancelRequested) {
                actions.add("CANCEL_REQUEST");
            }
        }
        if (actor.type() == ActorType.ADMIN && verifyPaused) {
            actions.add("REWORK_REVIEW");
        }
        return List.copyOf(actions);
    }
}
