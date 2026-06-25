import json
import math

# 读取三份原始数据
with open('/Users/admin/Documents/agentrt/agentrt/dgspace/agents/npcx/daily_basic_77_recalc.json', 'r') as f:
    daily_data = json.load(f)

with open('/Users/admin/Documents/agentrt/agentrt/dgspace/agents/npcx/fina_indicator_77_recalc.json', 'r') as f:
    fina_data = json.load(f)

with open('/Users/admin/Documents/agentrt/agentrt/dgspace/agents/npcx/stock_names_77.json', 'r') as f:
    name_data = json.load(f)

# 77家公司代码
codes = ["000021.SZ","000063.SZ","000100.SZ","000636.SZ","000657.SZ","000725.SZ","000988.SZ","001309.SZ","002008.SZ","002156.SZ","002185.SZ","002281.SZ","002371.SZ","002384.SZ","002407.SZ","002428.SZ","002436.SZ","002463.SZ","002475.SZ","002837.SZ","002851.SZ","002916.SZ","300014.SZ","300033.SZ","300059.SZ","300136.SZ","300223.SZ","300274.SZ","300285.SZ","300308.SZ","300394.SZ","300408.SZ","300433.SZ","300475.SZ","300476.SZ","300502.SZ","300548.SZ","300570.SZ","300604.SZ","300620.SZ","300666.SZ","300750.SZ","300857.SZ","301217.SZ","301308.SZ","301526.SZ","600030.SH","600105.SH","600110.SH","600111.SH","600176.SH","600183.SH","600392.SH","600487.SH","600498.SH","600522.SH","600549.SH","600584.SH","600703.SH","601138.SH","601318.SH","601869.SH","601899.SH","601958.SH","601991.SH","603259.SH","603986.SH","603993.SH","688008.SH","688012.SH","688041.SH","688146.SH","688256.SH","688498.SH","688525.SH","688797.SH","688981.SH"]

# 合并结果
results = []
missing = []

for code in codes:
    # 股票名称
    name = name_data.get(code, {}).get('name', '未知')
    industry = name_data.get(code, {}).get('industry', '未知')
    
    # daily_basic数据（取6/24的数据）
    db = daily_data.get(code, None)
    if db is None:
        missing.append(f"{code}: 无daily_basic数据")
        continue
    
    pe_ttm = db.get('pe_ttm')
    ps_ttm = db.get('ps_ttm')
    total_mv = db.get('total_mv')  # 万元
    
    # fina_indicator数据（取2025年报 end_date=20251231）
    fi = fina_data.get(code, None)
    if fi is None:
        # 尝试取最新一条
        missing.append(f"{code}: 无fina_indicator年报数据")
        netprofit_margin = None
        netprofit_yoy = None
        or_yoy = None
    else:
        # 取2025年报数据（如果有）或最新一条
        annual_data = None
        for record in (fi if isinstance(fi, list) else [fi]):
            ed = record.get('end_date', '')
            if ed == '20251231' or ed.startswith('2025'):
                annual_data = record
                break
        if annual_data is None:
            annual_data = fi[0] if isinstance(fi, list) and len(fi) > 0 else fi
        
        netprofit_margin = annual_data.get('netprofit_margin')
        netprofit_yoy = annual_data.get('netprofit_yoy')
        or_yoy = annual_data.get('or_yoy')
        grossprofit_margin = annual_data.get('grossprofit_margin')
    
    # 计算PEG和隐含PE
    # PEG = PE_TTM ÷ 净利润增速(%)
    # 隐含PE = PS_TTM ÷ 净利率(%÷100)
    
    # 注意：如果PS和净利率都用TTM口径，隐含PE = PE_TTM（数学恒等）
    # 所以我们标注两个值：
    # 1. PE_TTM（=TTM口径隐含PE）
    # 2. "年报口径隐含PE" = PS_TTM ÷ 年报净利率（这个会与PE_TTM不同，因为口径不一致）
    
    peg = None
    implied_pe_ttm = None  # = PE_TTM
    implied_pe_annual = None  # 年报口径
    
    if pe_ttm and pe_ttm > 0 and netprofit_yoy and netprofit_yoy > 0:
        peg = round(pe_ttm / netprofit_yoy, 2)
    
    if pe_ttm and pe_ttm > 0:
        implied_pe_ttm = round(pe_ttm, 2)  # TTM口径隐含PE = PE_TTM
    
    if ps_ttm and ps_ttm > 0 and netprofit_margin and netprofit_margin > 0:
        # 年报口径隐含PE（注意口径不一致）
        implied_pe_annual = round(ps_ttm / (netprofit_margin / 100), 1)
    
    # 评级
    def rate_pe(pe):
        if pe is None: return 'N/A'
        if pe <= 15: return '便宜'
        if pe <= 25: return '合理'
        if pe <= 40: return '略贵'
        if pe <= 80: return '偏贵'
        return '极贵'
    
    def rate_peg(peg):
        if peg is None: return 'N/A'
        if netprofit_yoy is None or netprofit_yoy <= 0: return '增速为负'
        if peg <= 1: return '低估'
        if peg <= 1.5: return '合理'
        if peg <= 2: return '偏贵'
        return '极贵'
    
    # 市值转换（万元→亿元）
    mv_billion = round(total_mv / 10000, 1) if total_mv else None
    
    result = {
        'code': code,
        'name': name,
        'industry': industry,
        'pe_ttm': pe_ttm,
        'ps_ttm': ps_ttm,
        'netprofit_margin_pct': netprofit_margin,  # 年报净利率（%）
        'netprofit_yoy_pct': netprofit_yoy,  # 年报净利润增速（%）
        'or_yoy_pct': or_yoy,  # 年报营收增速（%）
        'peg': peg,
        'implied_pe_ttm': implied_pe_ttm,  # = PE_TTM（数学恒等）
        'implied_pe_annual': implied_pe_annual,  # 年报口径（口径不一致）
        'mv_billion': mv_billion,
        'pe_rating': rate_pe(implied_pe_ttm),
        'peg_rating': rate_peg(peg),
        'peg_note': ''
    }
    
    # 增速不可持续标注
    if netprofit_yoy and netprofit_yoy > 200:
        result['peg_note'] = f'增速{netprofit_yoy}%为基数效应，PEG不可信'
    elif netprofit_yoy and netprofit_yoy < 0:
        result['peg_note'] = f'增速{netprofit_yoy}%为负，PEG无法计算'
    elif netprofit_margin and netprofit_margin < 5:
        result['peg_note'] = f'净利率{netprofit_margin}%极低，隐含PE波动风险大'
    
    results.append(result)

# 按PE_TTM排序（便宜→贵）
results.sort(key=lambda x: (x['pe_ttm'] is None, x['pe_ttm'] or 9999))

# 保存结果
with open('/Users/admin/Documents/agentrt/agentrt/dgspace/agents/npcx/valuation_results_77_recalc.json', 'w') as f:
    json.dump(results, f, ensure_ascii=False, indent=2)

# 输出统计
print(f"成功计算: {len(results)}家")
print(f"缺失数据: {len(missing)}家")
for m in missing:
    print(f"  {m}")

# 输出评级分布
from collections import Counter
pe_ratings = Counter(r['pe_rating'] for r in results)
peg_ratings = Counter(r['peg_rating'] for r in results)

print("\n=== PE_TTM评级分布 ===")
for k in ['便宜','合理','略贵','偏贵','极贵','N/A']:
    print(f"  {k}: {pe_ratings.get(k, 0)}家")

print("\n=== PEG评级分布 ===")
for k in ['低估','合理','偏贵','极贵','增速为负','N/A']:
    print(f"  {k}: {peg_ratings.get(k, 0)}家")

# 输出"双低估"公司（PE_TTM≤25 且 PEG≤1.5）
print("\n=== 双低估公司（PE_TTM≤25 且 PEG≤1.5）===")
dual_low = [r for r in results if r['pe_ttm'] and r['pe_ttm'] <= 25 and r['peg'] and r['peg'] <= 1.5 and r['netprofit_yoy_pct'] and r['netprofit_yoy_pct'] > 0]
for r in dual_low:
    print(f"  {r['name']}({r['code']}): PE_TTM={r['pe_ttm']}, PEG={r['peg']}, 净利率={r['netprofit_margin_pct']}%, 增速={r['netprofit_yoy_pct']}%")

if not dual_low:
    print("  无！")

# 输出"至少一种低估"公司
print("\n=== 至少一种低估（PE_TTM≤25 或 PEG≤1）===")
any_low = [r for r in results if (r['pe_ttm'] and r['pe_ttm'] <= 25) or (r['peg'] and r['peg'] <= 1 and r['netprofit_yoy_pct'] and r['netprofit_yoy_pct'] > 0)]
for r in any_low:
    peg_str = f"PEG={r['peg']}" if r['peg'] else "PEG=N/A"
    note = f" [{r['peg_note']}]" if r['peg_note'] else ""
    print(f"  {r['name']}({r['code']}): PE_TTM={r['pe_ttm']}, {peg_str}, 净利率={r['netprofit_margin_pct']}%, 增速={r['netprofit_yoy_pct']}%{note}")

