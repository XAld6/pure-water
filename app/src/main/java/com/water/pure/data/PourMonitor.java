package com.water.pure.data;

/**
 * 判断「本笔接水是否已经结束」。
 *
 * 服务端 sync 接口返回两个字段：
 *  - {@code workStatus}：设备工作状态，2 表示正在出水；
 *  - {@code identify}：官方未文档化。可能是本笔订单号，也可能是设备号/IMEI，
 *    甚至可能不返回。
 *
 * ───────────────────────── 设计取舍（重要） ─────────────────────────
 * 早期实现把「identify 缺失或与订单号不一致」直接当作「无法确认」，
 * 连续 5 次（约 5 秒）就判定失败并让用户去机旁核对。问题是：
 *  1. 如果 identify 其实是设备号，那么第一轮轮询就会失败 —— 接水功能整体不可用；
 *  2. 如果服务端不返回 identify，同样必然失败；
 *  3. 终态码交替时（例如 3,4,3,4…）永远凑不齐「连续两次相同」，会活锁到 10 分钟超时。
 *
 * 现在的规则：
 *  - identify 与订单号一致 → 强证据：连续两次相同的非运行状态即可结算；
 *  - identify 缺失 → 弱证据：连续 3 次非运行即可结算（UI 会提示「未取得订单标识」）；
 *  - identify 存在但不是本笔订单号 → 设备正在服务别的订单：
 *      · 设备仍在出水 → 继续等待（不会立刻判失败）；
 *      · 设备连续 12 次都在服务别的订单 → 判定「请到机旁核对」，避免白等 10 分钟；
 *      · 设备已停水 → 按弱证据处理（设备一次只服务一笔订单，停水即代表本笔结束）。
 *  - 状态缺失（网络抖动）→ 连续 5 次仍拿不到才判失败。
 *
 * 关键点：无论走哪条路径，**结算始终用本地保存的订单号**，
 * 观测结果只决定「什么时候停止等待」，因此弱证据不会导致结算错单。
 * ────────────────────────────────────────────────────────────────────
 */
public final class PourMonitor {

    public enum Decision { WAIT, READY_TO_CONFIRM, CHECK_AT_DEVICE }

    /** 设备正在出水的状态码 */
    public static final int RUNNING = 2;

    /** 连续多少次拿不到状态就放弃 */
    static final int MAX_MISSING = 5;

    /** 弱证据（identify 缺失或不匹配）需要连续多少次非运行状态 */
    static final int WEAK_STREAK = 3;

    /** 强证据下终态码交替时的兜底：连续这么多次非运行就放行 */
    static final int MAX_STOPPED_STREAK = 8;

    /** 设备持续在服务别的订单，多少次后提示用户去机旁核对 */
    static final int MAX_FOREIGN_RUNNING = 12;

    private final String orderNo;
    private Integer lastStoppedStatus;
    private int missing;
    private int stoppedStreak;
    private int foreignRunning;
    private boolean weakEvidence;

    public PourMonitor(String orderNo) {
        if (orderNo == null || orderNo.trim().isEmpty()) {
            throw new IllegalArgumentException("缺少启动订单号");
        }
        this.orderNo = orderNo;
    }

    /**
     * @param status   设备工作状态，null 表示本次轮询失败
     * @param identity sync 返回的 identify，可能为 null
     */
    public Decision observe(Integer status, String identity) {
        boolean identityPresent = identity != null && !identity.trim().isEmpty();
        boolean identityMatches = identityPresent && orderNo.equals(identity);

        // 1) 本次轮询失败（网络抖动）：不改变已有判断，只累计缺失次数
        if (status == null) {
            lastStoppedStatus = null;
            stoppedStreak = 0;
            return ++missing >= MAX_MISSING ? Decision.CHECK_AT_DEVICE : Decision.WAIT;
        }
        missing = 0;

        // 2) 设备正在出水
        if (status == RUNNING) {
            lastStoppedStatus = null;
            stoppedStreak = 0;
            if (identityPresent && !identityMatches) {
                // 设备在服务别人的订单：继续等，但有上限，避免白等到超时
                if (++foreignRunning >= MAX_FOREIGN_RUNNING) return Decision.CHECK_AT_DEVICE;
            } else {
                foreignRunning = 0;
            }
            return Decision.WAIT;
        }
        foreignRunning = 0;

        // 3) 设备已停水
        stoppedStreak++;
        if (identityMatches) {
            if (status.equals(lastStoppedStatus) || stoppedStreak >= MAX_STOPPED_STREAK) {
                return Decision.READY_TO_CONFIRM;
            }
            lastStoppedStatus = status;
            return Decision.WAIT;
        }

        // 弱证据：拿不到本笔订单标识，但设备确实已经不出水了
        if (stoppedStreak >= WEAK_STREAK) {
            weakEvidence = true;
            return Decision.READY_TO_CONFIRM;
        }
        return Decision.WAIT;
    }

    /** 本次判定是否只依赖「设备已停水」这一弱证据（UI 需要给出提示） */
    public boolean isWeakEvidence() {
        return weakEvidence;
    }

    /** 已经观察到的非运行状态连续次数（调试/测试用） */
    public int stoppedStreak() {
        return stoppedStreak;
    }
}
