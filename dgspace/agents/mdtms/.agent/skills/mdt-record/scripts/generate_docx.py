"""生成胡冲MDT病例讨论意见书DOCX文件"""
import os
import re
import zipfile
import xml.etree.ElementTree as ET
from datetime import datetime

W_NS = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
XML_NS = "http://www.w3.org/XML/1998/namespace"

def _w(tag):
    return f"{{{W_NS}}}{tag}"

def get_full_text(element):
    return "".join(t.text for t in element.iter(_w("t")) if t.text).strip()

def clear_tc(tc):
    for p in tc.findall(_w("p")):
        for r in p.findall(_w("r")):
            for t in r.findall(_w("t")):
                t.text = ""

def set_tc_text(tc, text):
    clear_tc(tc)
    p = tc.find(_w("p"))
    if p is None:
        p = ET.SubElement(tc, _w("p"))
    r = ET.SubElement(p, _w("r"))
    for i, line in enumerate(str(text).splitlines() or [""]):
        if i:
            ET.SubElement(r, _w("br"))
        t = ET.SubElement(r, _w("t"))
        t.set(f"{{{XML_NS}}}space", "preserve")
        t.text = line

PROJECT_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TEMPLATE_PATH = os.path.join(PROJECT_ROOT, "assets", "templates", "多学科协作诊治MDT病例讨论意见书.docx")
OUTPUT_DIR = os.path.join(PROJECT_ROOT, "assets", "cases")

# --- 填充数据 ---
patient_info = {
    "患者姓名": "胡冲",
    "性别": "女性",
    "年龄": "69岁",
    "民族": "",
    "过敏史": "",
    "家庭住址": "",
    "联系人及电话": "",
    "科别": "神经内科",
    "住院号/门诊号": "",
    "床号": "",
}

meeting_info = {
    "诊疗时间": "2026-05-08 09:00",
    "诊疗地点": "",
    "记录人": "",
}

pre_consultation_diagnosis = (
    "肺上叶恶性肿瘤\n"
    "主诉：阵发性刺激性干咳2个月，伴进行性消瘦、腰背部疼痛3周。\n"
    "关键检查：NSE 125.4 ng/mL（↑↑），Pro-GRP 2100 pg/mL（↑↑），血钠126 mmol/L（↓↓，SIADH），LDH 450 U/L（↑），Alb 36.5 g/L（↓），HGB 112 g/L（↓）。\n"
    "影像学：右下肺门中央型占位+纵隔及双侧肺门多发淋巴结肿大；肝脏多发低密度灶（肝转移）；T8、L2、右第4肋骨异常浓聚（骨转移）；颅脑MRI未见异常。"
)

discussion_opinion = (
    "⚠️AI生成，仅供人工修正与审核，未签发前不得作为临床执行依据。\n\n"
    "一、各科室意见\n\n"
    "1. 肿瘤科-张华（首席专家）：\n"
    "发起会诊，明确三个核心问题：病理确诊、分期判定、治疗方案确定。总结意见：确诊经典型小细胞肺癌，确定EP方案联合PD-1/PD-L1抑制剂治疗，2周期后评估后续路径。\n"
    "⚠️文本中张华总结分期为'cT2aN2M0局限期'，与胡冲实际广泛期分期矛盾。\n\n"
    "2. 病理科-王强：\n"
    "镜下典型SCLC形态，免疫组化CK+、TTF-1强+、Syn+、CgA+，Ki-67约78%，p40/p63-。驱动基因全阴性，PD-L1 TPS 18%低表达。诊断：经典型小细胞肺癌，非复合型。Ki-67高提示增殖活跃，需尽快启动规范治疗。\n"
    "⚠️上述病理数据来自会议原文，胡冲画像中尚未获病理确诊，需人工确认是否为胡冲本人结果。\n\n"
    "3. 胸外科-李敏：\n"
    "不推荐直接手术（N2多站淋巴结转移），建议新辅助免疫联合化疗2-4周期后评估：若降期→胸腔镜肺叶切除+系统性淋巴结清扫；若未降期→根治性放化疗+免疫巩固。围手术期需呼吸训练、血压控制、气道管理。\n"
    "⚠️新辅助后评估手术为局限期治疗路径，胡冲为ES-SCLC（肝+骨转移），广泛期通常不推荐手术，需主持专家确认。\n\n"
    "4. 神经科-赵林：\n"
    "颅脑MRI无脑转移证据，SCLC脑转移风险高需监测中枢神经症状，治疗缓解后建议行PCI；若出现神经异常需立即完善颅脑增强MRI。\n"
    "⚠️ES-SCLC伴肝骨转移时PCI循证依据不足，需综合评估。\n\n"
    "二、争议焦点\n"
    "1. 分期矛盾：文本结论为局限期cT2aN2M0，但胡冲系统数据为广泛期ES-SCLC（肝+骨转移），此为核心分歧点。\n"
    "2. 手术指征：胸外科推荐新辅助后评估手术，但广泛期SCLC标准治疗以全身化疗+免疫为主。\n"
    "3. PCI适应证：神经科建议治疗缓解后行PCI，但ES-SCLC伴肝骨转移时PCI循证不足。\n\n"
    "三、风险提示\n"
    "1. SIADH低钠血症（血钠126mmol/L）需在化疗前纠正。\n"
    "2. Ki-67 78%提示肿瘤增殖极快，需尽快启动治疗。\n"
    "3. 肝转移、骨转移（T8/L2承重骨）存在病理性骨折风险。\n"
    "4. 轻度贫血、低白蛋白血症影响化疗耐受性。\n\n"
    "四、待确认事项（黄灯门控）\n"
    "1. ⚠️分期需主持专家重新确认：以系统画像广泛期为准，还是以会议讨论局限期为准？\n"
    "2. ⚠️若确认为广泛期：新辅助后评估手术路径是否仍适用？\n"
    "3. ⚠️PCI适应证：ES-SCLC伴肝骨转移时是否推荐？\n"
    "4. ⚠️病理数据确认：会议原文中Ki-67、PD-L1等是否为胡冲本人结果？\n"
    "5. 骨转移（T8/L2承重骨）是否需放疗科会诊评估局部放疗指征？"
)

final_opinion = (
    "1. 经典型小细胞肺癌，非复合型（⚠️待胡冲本人病理确认）。\n"
    "2. 一线治疗方向：EP方案（依托泊苷+铂类）联合PD-1/PD-L1抑制剂。\n"
    "3. SIADH纠钠为化疗前必要前提，目标血钠>130mmol/L。\n"
    "4. 全程监测骨髓抑制、血压、气道情况。\n"
    "5. 2周期后复查CT评估疗效。\n"
    "6. 待主持专家确认分期后决定后续治疗路径。\n"
    "7. 加强营养支持，纠正贫血和低白蛋白血症。\n\n"
    "⚠️本意见含分期矛盾标注（文本局限期vs系统广泛期），需主持专家拍板后方可作为正式结论。\n\n"
    "⚠️AI生成，仅供人工修正与审核，未签发前不得作为临床执行依据。"
)

table_mapping = {
    "患者姓名": patient_info["患者姓名"],
    "性别": patient_info["性别"],
    "年龄": patient_info["年龄"],
    "民族": patient_info["民族"],
    "过敏史": patient_info["过敏史"],
    "家庭住址": patient_info["家庭住址"],
    "联系人及电话": patient_info["联系人及电话"],
    "会诊前诊断": pre_consultation_diagnosis,
    "多学科讨论意见（可电子打印）": discussion_opinion,
    "最终意见（可电子打印）": final_opinion,
    "诊疗时间": meeting_info["诊疗时间"],
    "诊疗地点": meeting_info["诊疗地点"],
    "记录人": meeting_info["记录人"],
}

para_mapping = [
    ("科别", patient_info["科别"]),
    ("住院号/门诊号", patient_info["住院号/门诊号"]),
    ("床号", patient_info["床号"]),
]


def main():
    if not os.path.exists(TEMPLATE_PATH):
        raise FileNotFoundError(f"模板文件不存在: {TEMPLATE_PATH}")

    ET.register_namespace("w", W_NS)
    ET.register_namespace("xml", XML_NS)

    with zipfile.ZipFile(TEMPLATE_PATH, "r") as zin:
        doc_xml = zin.read("word/document.xml")
    root = ET.fromstring(doc_xml)

    # Fill table cells
    for tbl in root.iter(_w("tbl")):
        for tr in tbl.findall(_w("tr")):
            tcs = tr.findall(_w("tc"))
            for i, tc in enumerate(tcs):
                text = get_full_text(tc).strip()
                text_norm = text.replace(" ", "").replace("\u3000", "")
                for k, v in table_mapping.items():
                    if k.replace(" ", "") == text_norm and i + 1 < len(tcs):
                        if v:
                            set_tc_text(tcs[i + 1], v)
                        break

    # Fill paragraph fields
    for p in root.iter(_w("p")):
        text = get_full_text(p)
        if "科别" in text and "住院号" in text:
            found_key = None
            for r in p.findall(_w("r")):
                r_text = get_full_text(r).strip()
                if r_text in ["科别", "住院号/门诊号", "床号"]:
                    found_key = r_text
                elif found_key:
                    rPr = r.find(_w("rPr"))
                    if rPr is not None and rPr.find(_w("u")) is not None:
                        val = next((v for k, v in para_mapping if k == found_key), "")
                        for t in r.findall(_w("t")):
                            if t.text:
                                spaces = len(t.text)
                                val_str = f" {val} " if val else " "
                                if len(val_str) < spaces:
                                    t.text = val_str.center(spaces)
                                else:
                                    t.text = val_str
                        found_key = None

    # Generate output
    ts = datetime.now().strftime("%Y%m%d%H%M%S")
    output_name = f"MDT病例讨论意见书_胡冲_81_{ts}.docx"
    output_path = os.path.join(OUTPUT_DIR, output_name)
    os.makedirs(OUTPUT_DIR, exist_ok=True)

    with zipfile.ZipFile(output_path, "w", zipfile.ZIP_DEFLATED) as zout:
        with zipfile.ZipFile(TEMPLATE_PATH, "r") as zin:
            for item in zin.infolist():
                if item.filename == "word/document.xml":
                    zout.writestr(item, ET.tostring(root, encoding="unicode", xml_declaration=True))
                else:
                    zout.writestr(item, zin.read(item.filename))

    print(f"文书生成成功: {output_path}")
    return output_path


if __name__ == "__main__":
    main()
