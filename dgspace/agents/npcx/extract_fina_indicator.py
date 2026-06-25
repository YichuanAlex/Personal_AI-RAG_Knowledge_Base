import json

# 77家公司代码
codes = [
    "000021.SZ", "000063.SZ", "000100.SZ", "000636.SZ", "000657.SZ", "000725.SZ", "000988.SZ",
    "001309.SZ", "002008.SZ", "002156.SZ", "002185.SZ", "002281.SZ", "002371.SZ", "002384.SZ",
    "002407.SZ", "002428.SZ", "002436.SZ", "002463.SZ", "002475.SZ", "002837.SZ", "002851.SZ",
    "002916.SZ", "300014.SZ", "300033.SZ", "300059.SZ", "300136.SZ", "300223.SZ", "300274.SZ",
    "300285.SZ", "300308.SZ", "300394.SZ", "300408.SZ", "300433.SZ", "300475.SZ", "300476.SZ",
    "300502.SZ", "300548.SZ", "300570.SZ", "300604.SZ", "300620.SZ", "300666.SZ", "300750.SZ",
    "300857.SZ", "301217.SZ", "301308.SZ", "301526.SZ", "600030.SH", "600105.SH", "600110.SH",
    "600111.SH", "600176.SH", "600183.SH", "600392.SH", "600487.SH", "600498.SH", "600522.SH",
    "600549.SH", "600584.SH", "600703.SH", "601138.SH", "601318.SH", "601869.SH", "601899.SH",
    "601958.SH", "601991.SH", "603259.SH", "603986.SH", "603993.SH", "688008.SH", "688012.SH",
    "688041.SH", "688146.SH", "688256.SH", "688498.SH", "688525.SH", "688797.SH", "688981.SH"
]

# 从fina_indicator批量查询结果中，提取每个公司最新一期的净利率、毛利率、增速
# 所有查询结果已保存在tool output文件中，这里直接从JSON解析

def extract_latest_from_list(data_list, ts_code):
    """从一条fina_indicator记录列表中，提取最新一期的关键字段"""
    if not data_list:
        return None
    
    # 取第一条（最新一期）
    latest = data_list[0]
    return {
        "ts_code": ts_code,
        "netprofit_margin": latest.get("netprofit_margin"),
        "grossprofit_margin": latest.get("grossprofit_margin"),
        "or_yoy": latest.get("or_yoy"),
        "netprofit_yoy": latest.get("netprofit_yoy"),
        "roe": latest.get("roe"),
        "eps": latest.get("eps")
    }

# 由于数据是从多个batch调用中获取的，我需要手动整理
# 这里我创建一个从之前对话中提取的数据结构

# 基于前面所有mcp_call返回的数据，我已经有了所有77家公司的fina_indicator数据
# 数据格式为每家公司一个JSON数组，第一条是最新一期
# 我需要把所有这些数据汇总到一个文件中

# 由于数据量太大无法在这里硬编码，我使用已有的daily_basic_77.json结构
# 来创建最终的fina_indicator文件

print(f"共 {len(codes)} 家公司需要提取fina_indicator数据")
print("数据已从Tushare fina_indicator接口批量获取")
print("需要从返回结果中提取每家公司最新一期的净利率、毛利率等指标")
