package com.zxp.dormrepair.controller;

import com.zxp.dormrepair.common.ApiResponses;
import com.zxp.dormrepair.common.BizException;
import com.zxp.dormrepair.domain.Actor;
import com.zxp.dormrepair.domain.OrderEventLog;
import com.zxp.dormrepair.dto.OrderSummaryView;
import com.zxp.dormrepair.dto.OrderView;
import com.zxp.dormrepair.dto.ReworkRequestCreate;
import com.zxp.dormrepair.dto.ReworkReviewRequest;
import com.zxp.dormrepair.dto.SubmitRequest;
import com.zxp.dormrepair.dto.TransitRequest;
import com.zxp.dormrepair.service.OrderService;
import com.zxp.dormrepair.service.TimerService;
import com.zxp.dormrepair.statemachine.OrderEvent;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 12 条命令 + 三个查询。接口地址与 SYS-003 第 3 节一致。
 *
 * <p>M1 还没有登录，身份从三个请求头读（X-Actor-Type / X-Actor-Id / X-Actor-Name）。
 * M4 前换成真正的 token 鉴权，service 一行不用改。
 */
@RestController
@RequestMapping("/api/v1")
public class OrderController {

    private final OrderService orders;
    private final TimerService timers;

    public OrderController(OrderService orders, TimerService timers) {
        this.orders = orders;
        this.timers = timers;
    }

    @PostMapping("/orders")
    public ResponseEntity<Map<String, Object>> submit(@RequestBody SubmitRequest req, HttpServletRequest http) {
        Actor me = com.zxp.dormrepair.common.ActorResolver.require(actor(http),
                com.zxp.dormrepair.statemachine.ActorType.STUDENT);
        OrderView view = orders.submit(req, me);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponses.ok(view));
    }

    @PostMapping("/orders/{no}/assign")
    public Map<String, Object> assign(@PathVariable String no,
                                      @RequestBody(required = false) TransitRequest req,
                                      HttpServletRequest http) {
        return ApiResponses.ok(orders.assign(no, orEmpty(req),
                com.zxp.dormrepair.common.ActorResolver.require(actor(http),
                        com.zxp.dormrepair.statemachine.ActorType.ADMIN,
                        com.zxp.dormrepair.statemachine.ActorType.SYSTEM)));
    }

    /** 楼栋批量派工；逐单独立事务，返回 ok/failed/skipped。 */
    @PostMapping("/buildings/{id}/assign")
    public Map<String, Object> assignBuilding(@PathVariable String id,
                                              @RequestBody(required = false) TransitRequest req,
                                              HttpServletRequest http) {
        return ApiResponses.ok(orders.assignBuilding(id, orEmpty(req),
                com.zxp.dormrepair.common.ActorResolver.require(actor(http),
                        com.zxp.dormrepair.statemachine.ActorType.ADMIN,
                        com.zxp.dormrepair.statemachine.ActorType.SYSTEM)));
    }

    @PostMapping("/orders/{no}/arrive")
    public Map<String, Object> arrive(@PathVariable String no,
                                      @RequestBody(required = false) TransitRequest req,
                                      HttpServletRequest http) {
        return ApiResponses.ok(orders.arrive(no, orEmpty(req), actor(http)));
    }

    /**
     * 楼栋级进楼打卡：界面上一次点击，背后每条 ASSIGNED 的单各生成一条 ARRIVE。
     * 已经在修的进 skipped，不让师傅为了"打个卡"被迫多按几次。
     */
    public record ArrivalBatch(Map<String, Integer> selection) {
    }

    @PostMapping("/buildings/{id}/arrive")
    public Map<String, Object> arriveBuilding(@PathVariable String id,
                                              @RequestBody(required = false) ArrivalBatch batch,
                                              HttpServletRequest http) {
        var worker = com.zxp.dormrepair.common.ActorResolver.require(actor(http),
                com.zxp.dormrepair.statemachine.ActorType.WORKER,
                com.zxp.dormrepair.statemachine.ActorType.ADMIN);
        return ApiResponses.ok(orders.arriveBuilding(id, worker, batch == null ? null : batch.selection()));
    }

    @PostMapping("/orders/{no}/no-show")
    public Map<String, Object> noShow(@PathVariable String no,
                                      @RequestBody(required = false) TransitRequest req,
                                      HttpServletRequest http) {
        return ApiResponses.ok(orders.noShow(no, orEmpty(req), actor(http)));
    }

    @PostMapping("/orders/{no}/finish")
    public Map<String, Object> finish(@PathVariable String no,
                                      @RequestBody(required = false) TransitRequest req,
                                      HttpServletRequest http) {
        return ApiResponses.ok(orders.finish(no, orEmpty(req), actor(http)));
    }

    @PostMapping("/orders/{no}/need-parts")
    public Map<String, Object> needParts(@PathVariable String no,
                                         @RequestBody(required = false) TransitRequest req,
                                         HttpServletRequest http) {
        return ApiResponses.ok(orders.needParts(no, orEmpty(req), actor(http)));
    }

    @PostMapping("/orders/{no}/parts-arrived")
    public Map<String, Object> partsArrived(@PathVariable String no,
                                            @RequestBody(required = false) TransitRequest req,
                                            HttpServletRequest http) {
        return ApiResponses.ok(orders.partsArrived(no, orEmpty(req),
                com.zxp.dormrepair.common.ActorResolver.require(actor(http),
                        com.zxp.dormrepair.statemachine.ActorType.ADMIN,
                        com.zxp.dormrepair.statemachine.ActorType.SYSTEM)));
    }

    @PostMapping("/orders/{no}/accept")
    public Map<String, Object> accept(@PathVariable String no,
                                      @RequestBody(required = false) TransitRequest req,
                                      HttpServletRequest http) {
        return ApiResponses.ok(orders.accept(no, orEmpty(req), actor(http)));
    }

    /** 目标路径：学生申请返修，只记录，不改变状态。 */
    @PostMapping("/orders/{no}/rework-request")
    public ResponseEntity<Map<String, Object>> reworkRequest(@PathVariable String no,
                                                             @RequestBody ReworkRequestCreate req,
                                                             HttpServletRequest http) {
        Actor student = com.zxp.dormrepair.common.ActorResolver.require(actor(http),
                com.zxp.dormrepair.statemachine.ActorType.STUDENT);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponses.ok(orders.requestRework(no, req, student)));
    }

    /** 旧验收驳回接口：已废弃。它会在没有管理员审查的情况下直接生成返修单。 */
    @PostMapping("/orders/{no}/reject")
    public Map<String, Object> reject(@PathVariable String no,
                                      @RequestBody(required = false) TransitRequest req,
                                      HttpServletRequest http) {
        throw BizException.gone("LEGACY_REJECT_DISABLED",
                "旧验收驳回已停用，请学生调用 /rework-request，管理员调用 /rework-review",
                "POST /api/v1/orders/{no}/rework-request + POST /api/v1/orders/{no}/rework-review");
    }

    /** 目标路径：管理员审查返修申请。 */
    @PostMapping("/orders/{no}/rework-review")
    public Map<String, Object> reworkReview(@PathVariable String no,
                                            @RequestBody ReworkReviewRequest req,
                                            HttpServletRequest http) {
        Actor admin = com.zxp.dormrepair.common.ActorResolver.require(actor(http),
                com.zxp.dormrepair.statemachine.ActorType.ADMIN);
        return ApiResponses.ok(orders.reviewRework(no, req, admin));
    }

    @PostMapping("/orders/{no}/cancel")
    public Map<String, Object> cancel(@PathVariable String no,
                                      @RequestBody(required = false) TransitRequest req,
                                      HttpServletRequest http) {
        return ApiResponses.ok(orders.cancel(no, orEmpty(req), actor(http)));
    }

    @PostMapping("/orders/{no}/cancel-request")
    public ResponseEntity<Map<String, Object>> cancelRequest(@PathVariable String no,
                                                             @RequestBody(required = false) TransitRequest req,
                                                             HttpServletRequest http) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponses.ok(orders.cancelRequest(no, orEmpty(req), actor(http))));
    }

    /** 系统到点自动验收。手动调时先判到没到点，没到点 422。 */
    @PostMapping("/orders/{no}/auto-accept")
    public Map<String, Object> autoAccept(@PathVariable String no, HttpServletRequest http) {
        Actor a = actor(http);
        if (a.type() != com.zxp.dormrepair.statemachine.ActorType.SYSTEM) {
            throw BizException.forbidden("自动验收只能由系统触发");
        }
        timers.fireOne(no, OrderEvent.AUTO_ACCEPT);
        return ApiResponses.ok(orders.detail(no));
    }

    /** 系统满期归档。手动调时同样先判到期。 */
    @PostMapping("/orders/{no}/archive")
    public Map<String, Object> archive(@PathVariable String no, HttpServletRequest http) {
        Actor a = actor(http);
        if (a.type() != com.zxp.dormrepair.statemachine.ActorType.SYSTEM) {
            throw BizException.forbidden("归档只能由系统触发");
        }
        timers.fireOne(no, OrderEvent.ARCHIVE);
        return ApiResponses.ok(orders.detail(no));
    }

    /** 管理员处理维修中撤销申请：走既有 CANCEL 状态边，并记录管理员决定原因。 */
    @PostMapping("/orders/{no}/admin-cancel")
    public Map<String, Object> adminCancel(@PathVariable String no,
                                           @RequestBody(required = false) TransitRequest req,
                                           HttpServletRequest http) {
        Actor admin = com.zxp.dormrepair.common.ActorResolver.require(actor(http),
                com.zxp.dormrepair.statemachine.ActorType.ADMIN);
        return ApiResponses.ok(orders.adminCancel(no, orEmpty(req), admin));
    }

    @GetMapping("/orders")
    public Map<String, Object> list(@RequestParam(required = false) String status,
                                    @RequestParam(defaultValue = "1") int page,
                                    @RequestParam(defaultValue = "50") int pageSize,
                                    @RequestParam(required = false) String view,
                                    HttpServletRequest http) {
        var admin = com.zxp.dormrepair.common.ActorResolver.require(actor(http),
                com.zxp.dormrepair.statemachine.ActorType.ADMIN);
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(pageSize, 200));
        boolean summary = "summary".equals(view);
        var result = summary ? orders.summarizeOrders(admin, status, safePage, safeSize)
                : orders.page(status, safePage, safeSize);
        var items = summary ? result.items().stream().map(order -> OrderSummaryView.of(order, admin)).toList()
                : result.items().stream().map(OrderView::of).toList();
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("items", items);
        out.put("total", result.total());
        out.put("page", result.page());
        out.put("pageSize", result.pageSize());
        out.put("hasMore", (long) result.page() * result.pageSize() < result.total());
        return ApiResponses.ok(out);
    }

    @GetMapping("/orders/{no}")
    public Map<String, Object> detail(@PathVariable String no, HttpServletRequest http) {
        return ApiResponses.ok(orders.detailForActor(no, actor(http)));
    }

    @GetMapping("/orders/{no}/events")
    public Map<String, Object> events(@PathVariable String no,
                                      @RequestParam(defaultValue = "1") int page,
                                      @RequestParam(defaultValue = "50") int pageSize,
                                      HttpServletRequest http) {
        List<OrderEventLog> all = orders.detailForActor(no, actor(http)).events();
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(pageSize, 200));
        int from = Math.min(all.size(), (safePage - 1) * safeSize);
        int to = Math.min(all.size(), from + safeSize);
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("items", all.subList(from, to));
        out.put("total", all.size());
        out.put("page", safePage);
        out.put("pageSize", safeSize);
        out.put("hasMore", (long) safePage * safeSize < all.size());
        return ApiResponses.ok(out);
    }

    private static Actor actor(HttpServletRequest http) {
        return com.zxp.dormrepair.common.ActorResolver.resolve(http);
    }    private static TransitRequest orEmpty(TransitRequest req) {
        return req == null
                ? new TransitRequest(null, null, null, null, null, null, null, null, null, null, null)
                : req;
    }
}
