import json

# 读取6/24 daily_basic数据（全市场拉取）
with open('/Users/admin/Documents/agentrt/.run/data/tool-output/tool_efbd91b90001vMB6ZkY0B', 'r') as f:
    all_daily = json.load(f)

# 77家公司代码
codes = ["000021.SZ","000063.SZ","000100.SZ","000636.SZ","000657.SZ","000725.SZ","000988.SZ","001309.SZ","002008.SZ","002156.SZ","002185.SZ","002281.SZ","002371.SZ","002384.SZ","002407.SZ","002428.SZ","002436.SZ","002463.SZ","002475.SZ","002837.SZ","002851.SZ","002916.SZ","300014.SZ","300033.SZ","300059.SZ","300136.SZ","300223.SZ","300274.SZ","300285.SZ","300308.SZ","300394.SZ","300408.SZ","300433.SZ","300475.SZ","300476.SZ","300502.SZ","300548.SZ","300570.SZ","300604.SZ","300620.SZ","300666.SZ","300750.SZ","300857.SZ","301217.SZ","301308.SZ","301526.SZ","600030.SH","600105.SH","600110.SH","600111.SH","600176.SH","600183.SH","600392.SH","600487.SH","600498.SH","600522.SH","600549.SH","600584.SH","600703.SH","601138.SH","601318.SH","601869.SH","601899.SH","601958.SH","601991.SH","603259.SH","603986.SH","603993.SH","688008.SH","688012.SH","688041.SH","688146.SH","688256.SH","688498.SH","688525.SH","688797.SH","688981.SH"]

# 从全市场数据中筛选77家公司
daily_77 = {}
for row in all_daily:
    code = row.get('ts_code', '')
    if code in codes:
        daily_77[code] = {
            'pe_ttm': row.get('pe_ttm'),
            'ps_ttm': row.get('ps_ttm'),
            'pb': row.get('pb'),
            'total_mv': row.get('total_mv'),
            'close': row.get('close')
        }

print(f"从全市场数据中找到77家公司中的: {len(daily_77)}家")

# 读取fina_indicator数据（之前拉取的历史数据）
with open('/Users/admin/Documents/agentrt/agentrt/dgspace/agents/npcx/fina_indicator_77.json', 'r') as f:
    fina_77 = json.load(f)

# 读取stock_names
with open('/Users/admin/Documents/agentrt/agentrt/dgspace/agents/npcx/stock_names_77.json', 'r') as f:
    names_77 = json.load(f)

# 关键修正：从fina_indicator中提取2025年报数据（end_date=20251231）
# 而不是"最新一条"
fina_annual = {}
for code, records in fina_77.items():
    if not isinstance(records, list):
        records = [records]
    
    # 查找2025年报（end_date=20251231）
    annual = None
    for r in records:
        ed = str(r.get('end_date', ''))
        if '20251231' in ed:
            annual = r
            break
    
    # 如果没有2025年报，取最接近的
    if annual is None:
        # 按end_date降序排序，取最新的年报或Q3
        sorted_records = sorted(records, key=lambda x: str(x.get('end_date', '')), reverse=True)
        for r in sorted_records:
            ed = str(r.get('end_date', ''))
            if ed.endswith('1231'):  # 年报
                annual = r
                break
        if annual is None:
            annual = sorted_records[0] if sorted_records else None
    
    if annual:
        fina_annual[code] = {
            'netprofit_margin': annual.get('netprofit_margin'),
            'netprofit_yoy': annual.get('netprofit_yoy'),
            'or_yoy': annual.get('or_yoy'),
            'grossprofit_margin': annual.get('grossprofit_margin'),
            'end_date': str(annual.get('end_date', ''))
        }

print(f"fina_indicator年报数据: {len(fina_annual)}家")

# 合并计算
results = []
missing_codes = []

for code in codes:
    name = names_77.get(code, {}).get('name', '未知')
    industry = names_77.get(code, {}).get('industry', '未知')
    
    db = daily_77.get(code)
    fi = fina_annual.get(code)
    
    if db is None:
        missing_codes.append(code)
        continue
    
    pe_ttm = db.get('pe_ttm')
    ps_ttm = db.get('ps_ttm')
    total_mv = db.get('total_mv')
    close = db.get('close')
    
    netprofit_margin = fi.get('netprofit_margin') if fi else None
    netprofit_yoy = fi.get('netprofit_yoy') if fi else None
    or_yoy = fi.get('or_yoy') if fi else None
    grossprofit_margin = fi.get('grossprofit_margin') if fi else None
    end_date = fi.get('end_date') if fi else None
    
    # 计算
    # 核心发现：PE_TTM本身就是最可靠的估值指标
    # 因为 PE = PS÷净利率（同一口径下数学恒等）
    # 所以隐含PE(TTM) = PE_TTM
    
    peg = None
    if pe_ttm and pe_ttm > 0 and netprofit_yoy and netprofit_yoy > 0:
        peg = round(pe_ttm / netprofit_yoy, 2)
    
    # 年报口径隐含PE（仅参考，口径不一致）
    implied_pe_annual = None
    if ps_ttm and ps_ttm > 0 and netprofit_margin and netprofit_margin > 0:
        implied_pe_annual = round(ps_ttm / (netprofit_margin / 100), 1)
    
    # 市值转换
    mv_billion = round(total_mv / 10000, 1) if total_mv else None
    
    # 评级
    def rate_pe(pe):
        if pe is None or pe <= 0: return '亏损/N/A'
        if pe <= 15: return '便宜'
        if pe <= 25: return '合理'
        if pe <= 40: return '略贵'
        if pe <= 80: return '偏贵'
        return '极贵'
    
    def rate_peg(peg_val, yoy):
        if peg_val is None: return 'N/A'
        if yoy is None or yoy <= 0: return '增速为负'
        if yoy > 200: return '基数效应'
        if peg_val <= 1: return '低估'
        if peg_val <= 1.5: return '合理'
        if peg_val <= 2: return '偏贵'
        return '极贵'
    
    result = {
        'code': code,
        'name': name,
        'industry': industry,
        'close_624': close,
        'pe_ttm': pe_ttm,  # = TTM口径隐含PE（最可靠）
        'ps_ttm': ps_ttm,
        'netprofit_margin_pct': netprofit_margin,
        'netprofit_yoy_pct': netprofit_yoy,
        'or_yoy_pct': or_yoy,
        'grossprofit_margin_pct': grossprofit_margin,
        'peg': peg,
        'implied_pe_annual': implied_pe_annual,  # 年报口径（仅参考）
        'mv_billion': mv_billion,
        'fina_end_date': end_date,
        'pe_rating': rate_pe(pe_ttm),
        'peg_rating': rate_peg(peg, netprofit_yoy),
    }
    
    results.append(result)

# 按PE_TTM排序
results.sort(key=lambda x: (x['pe_ttm'] is None, x['pe_ttm'] or float('inf')))

# 保存
with open('/Users/admin/Documents/agentrt/agentrt/dgspace/agents/npcx/valuation_results_77_recalc.json', 'w') as f:
    json.dump(results, f, ensure_ascii=False, indent=2)

# 统计
from collections import Counter
pe_ratings = Counter(r['pe_rating'] for r in results)
peg_ratings = Counter(r['peg_rating'] for r in results)

print(f"\n成功计算: {len(results)}家")
print(f"缺失: {len(missing_codes)}家 - {missing_codes}")

print("\n=== PE_TTM评级分布（=正确隐含PE）===")
for k in ['便宜','合理','略贵','偏贵','极贵','亏损/N/A']:
    print(f"  {k}: {pe_ratings.get(k, 0)}家")

print("\n=== PEG评级分布 ===")
for k in ['低估','合理','偏贵','极贵','基数效应','增速为负','N/A']:
    print(f"  {k}: {peg_ratings.get(k, 0)}家")

# 双低估（PE≤25 且 PEG≤1.5 且 增速>0）
dual_low = [r for r in results if r['pe_ttm'] and r['pe_ttm'] <= 25 and r['peg'] and r['peg'] <= 1.5 and r['netprofit_yoy_pct'] and r['netprofit_yoy_pct'] > 0 and r['netprofit_yoy_pct'] <= 200]
print(f"\n=== 双低估（PE_TTM≤25 且 PEG≤1.5 且 增速0-200%）===")
for r in dual_low:
    print(f"  {r['name']}({r['code']}): PE={r['pe_ttm']}, PEG={r['peg']}, 净利率={r['netprofit_margin_pct']}%, 增速={r['netprofit_yoy_pct']}%, PS={r['ps_ttm']}")

if not dual_low:
    print("  无双低估公司！")

# 便宜（PE≤15）
cheap = [r for r in results if r['pe_ttm'] and r['pe_ttm'] <= 15]
print(f"\n=== PE≤15（便宜）===")
for r in cheap:
    print(f"  {r['name']}({r['code']}): PE={r['pe_ttm']}, PEG={r['peg']}, 净利率={r['netprofit_margin_pct']}%, 增速={r['netprofit_yoy_pct']}%, PS={r['ps_ttm']}")

# 输出全部77家数据表格
print("\n=== 全部77家公司修正后估值表 ===")
print("| # | 公司 | 行业 | PE_TTM | PS_TTM | 净利率% | 增速% | PEG | PE评级 | PEG评级 | 市值亿 | 数据期 |")
for i, r in enumerate(results, 1):
    nm_str = r['netprofit_margin_pct'] if r['netprofit_margin_pct'] else 'N/A'
    yoy_str = r['netprofit_yoy_pct'] if r['netprofit_yoy_pct'] else 'N/A'
    peg_str = r['peg'] if r['peg'] else 'N/A'
    pe_str = r['pe_ttm'] if r['pe_ttm'] else 'N/A'
    ps_str = r['ps_ttm'] if r['ps_ttm'] else 'N/A'
    mv_str = r['mv_billion'] if r['mv_billion'] else 'N/A'
    ed_str = r['fina_end_date'] if r['fina_end_date'] else 'N/A'
    print(f"| {i} | {r['name']} | {r['industry']} | {pe_str} | {ps_str} | {nm_str} | {yoy_str} | {peg_str} | {r['pe_rating']} | {r['peg_rating']} | {mv_str} | {ed_str} |")

