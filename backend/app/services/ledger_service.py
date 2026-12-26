from __future__ import annotations

import json
from collections import defaultdict

# 基准参考汇率（兑换为 CNY；生产可对接定时刷新汇率源）
EXCHANGE_RATES_TO_CNY: dict[str, float] = {
    "CNY": 1.0,
    "USD": 7.22,
    "EUR": 7.82,
    "JPY": 0.048,
    "HKD": 0.92,
    "GBP": 9.15,
    "THB": 0.21,
    "KRW": 0.0052,
    "SGD": 5.38,
    "AUD": 4.72,
    "TWD": 0.225,
}


def get_rate_to_cny(currency: str) -> float:
    return EXCHANGE_RATES_TO_CNY.get(currency.upper(), 1.0)


def compute_splits_cny(
    amount_cny: float,
    split_mode: str,
    participant_user_ids: list[str],
    custom_splits: dict[str, float],
    rate_to_cny: float,
    fallback_payer_id: str,
) -> dict[str, float]:
    if split_mode == "CUSTOM" and custom_splits:
        total_raw = sum(custom_splits.values())
        if total_raw <= 0:
            return {fallback_payer_id: round(amount_cny, 2)}
        # 若传入金额按原币种计，按比例归一至 amount_cny
        result: dict[str, float] = {}
        assigned = 0.0
        keys = list(custom_splits.keys())
        for idx, uid in enumerate(keys):
            if idx == len(keys) - 1:
                share = round(amount_cny - assigned, 2)
            else:
                share = round(amount_cny * (custom_splits[uid] / total_raw), 2)
                assigned += share
            result[uid] = share
        return result

    members = participant_user_ids or [fallback_payer_id]
    n = len(members)
    base = round(amount_cny / n, 2)
    result = {}
    assigned = 0.0
    for idx, uid in enumerate(members):
        if idx == n - 1:
            result[uid] = round(amount_cny - assigned, 2)
        else:
            result[uid] = base
            assigned += base
    return result


def simplify_debts(expenses: list, user_map: dict[str, dict]) -> dict:
    """
    计算多人旅途总花费、分类统计、个人净额，并用贪心算法生成最少转账次数的 AA 结算清单
    """
    total_cny = 0.0
    by_category: dict[str, float] = defaultdict(float)
    paid_by_user: dict[str, float] = defaultdict(float)
    owed_by_user: dict[str, float] = defaultdict(float)

    for exp in expenses:
        total_cny += exp.amount_cny
        by_category[exp.category] += exp.amount_cny
        paid_by_user[exp.payer_user_id] += exp.amount_cny
        splits = json.loads(exp.splits_json or "{}")
        for uid, share in splits.items():
            owed_by_user[uid] += float(share)

    all_uids = sorted(set(paid_by_user.keys()) | set(owed_by_user.keys()))
    balances: dict[str, float] = {}
    member_summaries = []
    for uid in all_uids:
        paid = round(paid_by_user[uid], 2)
        owed = round(owed_by_user[uid], 2)
        net = round(paid - owed, 2)  # >0 表示别人欠他，<0 表示他需付给别人
        balances[uid] = net
        u = user_map.get(uid, {"nickname": uid, "avatar_emoji": "👤"})
        member_summaries.append(
            {
                "user_id": uid,
                "nickname": u["nickname"],
                "avatar_emoji": u["avatar_emoji"],
                "paid_cny": paid,
                "should_pay_cny": owed,
                "net_balance_cny": net,
            }
        )

    creditors = [[uid, bal] for uid, bal in balances.items() if bal > 0.01]
    debtors = [[uid, -bal] for uid, bal in balances.items() if bal < -0.01]
    creditors.sort(key=lambda x: x[1], reverse=True)
    debtors.sort(key=lambda x: x[1], reverse=True)

    transfers = []
    ci = di = 0
    while ci < len(creditors) and di < len(debtors):
        c_uid, c_amt = creditors[ci]
        d_uid, d_amt = debtors[di]
        pay = round(min(c_amt, d_amt), 2)
        if pay > 0.01:
            transfers.append(
                {
                    "from_user_id": d_uid,
                    "from_nickname": user_map.get(d_uid, {}).get("nickname", d_uid),
                    "to_user_id": c_uid,
                    "to_nickname": user_map.get(c_uid, {}).get("nickname", c_uid),
                    "amount_cny": pay,
                }
            )
        creditors[ci][1] = round(c_amt - pay, 2)
        debtors[di][1] = round(d_amt - pay, 2)
        if creditors[ci][1] <= 0.01:
            ci += 1
        if debtors[di][1] <= 0.01:
            di += 1

    return {
        "total_cny": round(total_cny, 2),
        "expense_count": len(expenses),
        "by_category": {k: round(v, 2) for k, v in by_category.items()},
        "member_summaries": member_summaries,
        "settlement_transfers": transfers,
        "supported_currencies": EXCHANGE_RATES_TO_CNY,
    }
