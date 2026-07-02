#!/usr/bin/env python3
"""Generate 120 medical documents + 150 queries for RAG stress testing."""
import json, re, os, random

random.seed(42)

DEPT_CONTENTS = [
    # 心血管
    ("心血管_急性心肌梗死诊疗", "STEMI诊断标准：持续胸痛>20分钟，相邻导联ST段抬高≥1mm或新发LBBB，肌钙蛋白升高>99百分位。急诊：嚼服阿司匹林300mg+替格瑞洛180mg，肝素抗凝。首选PCI，门球时间<90分钟。无法120分钟内PCI者溶栓。溶栓禁忌：活动性出血、近3月脑卒中。二级预防：阿司匹林100mg终身，阿托伐他汀40mg，美托洛尔47.5mg，培哚普利4mg。"),
    ("心血管_高血压诊疗规范", "高血压≥140/90mmHg。一线药物：ACEI培哚普利4-8mg、ARB缬沙坦80-160mg、CCB氨氯地平5-10mg、利尿剂氢氯噻嗪12.5-25mg。联合A+C首选。合并糖尿病目标<130/80。顽固性高血压：三种药物含利尿剂仍不达标。继发性高血压筛查：肾动脉狭窄、原醛、嗜铬细胞瘤。"),
    ("心血管_心力衰竭管理", "HFrEF LVEF≤40%标准治疗：ARNI沙库巴曲缬沙坦起始24/26mg bid，联用β阻滞剂比索洛尔/卡维地洛、MRA螺内酯、SGLT2i达格列净10mg。LVEF≤35%+LBBB QRS≥130ms考虑CRT。出院前启动GDMT，2周随访。BNP每3-6月复查。终末期考虑心脏移植。"),
    ("心血管_房颤抗凝治疗", "房颤CHA2DS2-VASc≥2分启动抗凝。NOAC优于华法林：达比加群150mg bid、利伐沙班20mg qd、阿哌沙班5mg bid、艾多沙班60mg qd。颅内出血风险低50%，eGFR<15禁用。左心耳封堵适用于长期抗凝禁忌。围手术期低危停抗凝24-48h。"),
    ("心血管_血脂异常防治", "极高危LDL-C<1.4mmol/L且降幅≥50%。他汀：阿托伐他汀20-80mg或瑞舒伐他汀10-40mg。不耐受联合依折麦布10mg。不达标+PCSK9抑制剂依洛尤单抗140mg q2w。TG>5.6mmol/L需非诺贝特防胰腺炎。Lp(a)>50mg/dL用PCSK9i可降低25%。"),
    ("心血管_心脏瓣膜病", "主动脉瓣狭窄AVA<1.0cm²有症状或LVEF<50%手术。TAVR适用于外科高危。二尖瓣反流器质性优先修复，功能性优化GDMT后重度+LVEF>30%考虑MitraClip。感染性心内膜炎预防仅高危人群口腔操作前阿莫西林2g。"),
    ("心血管_主动脉综合征", "主动脉夹层Stanford A外科急诊，B药物除非复杂型。典型症状：突发撕裂样胸背痛。CTA首选，敏感度98%。目标SBP 100-120mmHg，心率<60bpm。β阻滞剂艾司洛尔联合尼卡地平/硝普钠。马凡每6-12月监测主动脉直径。"),
    ("心血管_肺动脉高压", "PAH血流动力学mPAP≥25+PAWP≤15+PVR>3WU。靶向药：内皮素受体拮抗剂波生坦、PDE5i西地那非、sGC激动剂利奥西呱、前列环素类依前列醇。初始联合优于序贯。高危患者静脉前列环素+双口服。钙拮抗剂仅血管反应阳性者。"),
    ("心血管_心源性猝死预防", "LVEF≤35%+NYHA II-III级植入ICD。缺血性心肌病血运重建后90天重评。非缺血性最佳药物治疗3-9月。ICD不适用于预期寿命<1年。穿戴式除颤器作桥接。β阻滞剂美托洛尔/卡维地洛最大化耐受剂量。"),
    ("心血管_微血管疾病", "CMD分类：1型无阻塞CAD无心肌病、2型心肌病、3型阻塞CAD。微血管心绞痛冠造正常+CFR<2.0或IMR≥25。危险因素：高血压LVH、糖尿病、吸烟。治疗：β阻滞剂+CCB+ACEI+他汀。雷诺嗪500-1000mg bid用于难治。"),

    # 内分泌  
    ("内分泌_2型糖尿病管理", "二甲双胍一线500mg qd起始至2000mg，eGFR<30禁用。HbA1c不达标联合SGLT2i达格列净10mg或GLP-1RA司美格鲁肽0.25mg至1.0mg周或DPP-4i西格列汀100mg。胰岛素指征HbA1c>9.0%或FMG>11.1。基础胰岛素起始10U。肥胖优先SGLT2i减重2-4kg，司美格鲁肽减5-10kg。替西帕肽减重20-27%。"),
    ("内分泌_甲状腺结节", "TI-RADS分级决定FNA。分化型甲癌半切≤1cm无高危vs全切≥4cm或转移或家族史。RAI高危治疗。术后TSH抑制。泌乳素瘤卡麦角林0.25mg周起始。肢端肥大症经蝶手术一线，残余用奥曲肽LAR。"),
    ("内分泌_骨质疏松", "DXA T≤-2.5或脆性骨折诊断。双膦酸盐阿仑膦酸钠70mg周一线。地舒单抗60mg q6m肾不全安全。特立帕肽严重骨质疏松。Romosozumab极高风险。钙1200mg日+维生素D 800-2000IU日。D缺乏25(OH)D<20ng/mL，D3 50000IU周×8周。"),
    ("内分泌_肾上腺疾病", "原醛ARR>30筛查，盐水负荷确诊，AVS分型。单侧APA腹腔镜切除，双侧BAH螺内酯。嗜铬细胞瘤血浆MN或24h尿MN/NMN。术前α阻滞剂7-14天。肾上腺意外瘤>1cm评估功能，<4cm无功能随访。"),
    ("内分泌_PCOS与更年期", "PCOS鹿特丹三选二：排卵障碍、高雄激素、多囊形态。治疗：减重5%、口服避孕药抗雄、二甲双胍改善IR、来曲唑优于克罗米芬。更年期MHT雌激素±孕激素。MHT禁忌：乳腺癌、原因不明阴道出血。Turner生长激素+雌激素。"),
    ("内分泌_钙磷代谢", "原发甲旁亢高钙低磷PTH升高。无症状>50岁手术。超声/99mTc定位。维生素D缺乏补充D3 50000IU周×8周。骨软化症低钙低磷+ALP升高。肠道吸收不良注射D3或骨化三醇。肿瘤性骨软化FGF23升高+切除间质瘤。"),
    ("内分泌_肥胖管理", "超重BMI≥24肥胖≥28。腹型腰围男≥90女≥85。减重目标6月减5-10%。药物：奥利司他120mg tid、司美格鲁肽减重15%、替西帕肽减重20-27%。手术BMI≥37.5或≥32.5合并症。袖状胃或胃转流。术后终身随访微量元素。"),
    ("内分泌_DKA与HHS", "DKA血糖>13.9+酮体阳性+AG增高酸中毒pH<7.3。HHS血糖>33.3+血渗>320无显著酮体。DKA治疗：0.9%NS 15-20mL/kg/h。血糖<13.9改5%GS+胰岛素。胰岛素0.1U/kg/h IV至酮症消失。血钾<5.2即补钾。"),
    ("内分泌_垂体疾病", "垂体腺瘤功能性与无功能。高泌乳素血症卡麦角林。肢端肥大症OGTT GH谷值>1ng/mL诊断。库欣病经蝶手术。继发性肾上腺皮质功能减退需应激氢化可的松。"),
    ("内分泌_糖尿病肾病", "SGLT2i达格列净恩格列净eGFR≥20可用。eGFR 30-59二甲双胍减量<30禁用。GLP-1RA eGFR≥15可用。每年查UACR+eGFR。血压目标<130/80，ACEI/ARB一线。"),

    # 消化
    ("消化_HP根除治疗", "13C呼气试验金标准诊断Hp。含铋剂四联14天PPI+铋剂+阿莫西林+克拉霉素/甲硝唑/左氧氟沙星/四环素+呋喃唑酮。克拉霉素耐药>15%避免。根除后4-8周复查。一线根除率>90%。"),
    ("消化_胃癌筛查", "Hp阳性+萎缩肠化根除后胃镜随访，广泛萎缩每3年。血清PGI/PGII<3+胃泌素17增高提示萎缩。早期胃癌ESD指征：分化型、无溃疡、≤2cm、M或SM1。林奇综合征MMR检测。"),
    ("消化_炎症性肠病", "5-ASA美沙拉嗪轻中度UC。硫唑嘌呤2-2.5mg/kg或甲氨蝶呤15mg周。抗TNFα英夫利西单抗阿达木单抗一线。维得利珠单抗肠选择。乌司奴单抗抗IL-12/23。JAKi托法替布用于TNF失败。UC重度激素3天无效→英夫利西单抗或环孢素。"),
    ("消化_肝硬化管理", "代偿vs失代偿。CHB抗病毒恩替卡韦替诺福韦。非选择性β阻滞剂普萘洛尔一级预防静脉曲张。腹水限钠<2g日+螺内酯+呋塞米。SBP腹水PMN>250用头孢三代。HRS-AKI白蛋白+特利加压素。肝脑病乳果糖+利福昔明。"),
    ("消化_胰腺炎", "急性胰腺炎：上腹痛+淀粉酶脂肪酶>3×ULN+CT。病因胆源40%酒精30%高TG>11.3。液体复苏RL 5-10mL/kg/h。营养早期口服低脂，重症48h内鼻饲。抗生素仅感染性坏死。胆源性ERCP+EST。"),
    ("消化_结直肠癌筛查", "一般风险45岁起。FIT每年或结肠镜每10年。ADR>30%。高危CRC一级亲或IBD更早。术后监测：Ⅰ期1年→3年→每5年。Ⅱ-Ⅲ期术前胸腹盆CT+CEA。"),
    ("消化_自身免疫性肝炎", "AIH IgG升高+自身抗体ANA/SMA或LKM1+界面性肝炎。泼尼松0.5-1mg/kg+硫唑嘌呤1-2mg/kg。布地奈德3mg tid轻中度。缓解AST<2×ULN+IgG正常+肝活检无界面性肝炎。替代：霉酚酸酯。"),
    ("消化_胆道系统疾病", "胆石症超声首选。有症状LC。胆囊息肉>10mm单发快速生长→LC。急性胆囊炎Tokyo III级早期LC。胆总管结石ERCP/EST+球囊取石+LC。胆管炎SIRS+黄疸+胆道引流。"),
    ("消化_MAFLD", "肝脏脂肪变性+超重/肥胖/T2DM/代谢障碍。FIB-4<1.3排除进展期纤维化。TE LSM≥8kPa F2+。减重减7-10%改善炎症。地中海模式限果糖。维生素E 800IU日。Resmetirom FDA批准F2-F3。"),
    ("消化_GERD与Barrett", "GERD烧心反酸。PPI试验奥美拉唑20mg bid。食管pH监测pH<4时间>4.2%。Barrett肠化：无每3-5年监测，低度6月内消融。EMR可见病变，RFA平坦消融。"),

    # 呼吸
    ("呼吸_哮喘治疗", "哮喘可逆性气道阻塞FEV1变化≥200mL或12%。GINA阶梯：Step1按需低剂量ICS福莫特罗。Step5抗IgE奥马珠单抗或抗IL-5美泊利珠单抗或度普利尤单抗。严重哮喘Eos≥300或FeNO≥25。"),
    ("呼吸_COPD管理", "COPD FEV1/FVC<0.7。GOLD 1 FEV1≥80% 4<30%。ABCD分组。A支扩剂 B LABA+LAMA E Eos≥100+≥2加重加ICS。肺康复疫苗。LTOT PaO2≤55需>15h/日。Lung volume reduction。"),
    ("呼吸_肺炎诊治", "CAP CURB-65评分≥3分重症住院。肺炎链球菌最常见。非典型支原体衣原体军团菌。重症覆盖非典型。降钙素原PCT<0.25停药。48-72h评估。"),
    ("呼吸_肺癌靶向治疗", "NSCLC占85%。EGFR突变奥希替尼80mg qd PFS 18.9月。ALK融合阿来替尼600mg bid PFS 34.8月。ROS1融合克唑替尼250mg bid或恩曲替尼600mg qd。免疫帕博利珠单抗PD-L1≥50%单药。小细胞卡铂VP-16。脑转移奥希替尼+贝伐珠单抗。"),
    ("呼吸_MDR-TB治疗", "活动TB Xpert MTB/RIF金标准2h。标准方案2HRZE/4HR。MDR-TB方案BPaLM贝达喹啉普托马尼利奈唑胺±莫西沙星24-26周。咯血支气管动脉栓塞。"),
    ("呼吸_真菌感染", "曲霉病IPA GM试验影像学伏立康唑6mg/kg q12×2D→4mg/kg q12浓度1-5μg/mL。CPA伊曲康唑200mg qd。毛霉病两性霉素B手术切除。艾沙康唑泊沙康唑补救。"),
    ("呼吸_间质性肺炎", "IPF HRCT确诊基底部蜂窝样网状。吡非尼酮减少FVC下降50%。尼达尼布150mg bid肝酶监测。肺移植唯一改变生存。NSIP MCP/MMF+泼尼松。OP激素免疫调节。"),
    ("呼吸_睡眠呼吸暂停", "OSA AHI≥5次/h。CPAP AHI≥15或5-14+症状/高血压/房颤。APAP 4-20cmH2O。减重10%降AHI 26%。UPPP仅AHI<15非肥胖。"),
    ("呼吸_胸腔积液", "Light准则判断渗出漏出。恶性肿瘤胸水滑石粉胸膜固定。脓胸胸管引流+纤溶。乳糜胸甘油三酯>110mg/dL禁食PN手术。"),
    ("呼吸_COVID后遗症", "PASC急性感染≥3月后≥2月症状。疲劳最常见脑雾认知下降呼吸困难。肺功能限制+弥散↓。cMRI排查心肌炎。POTS→盐+水分+氟氢可的松。分级康复多学科门诊。"),
]

os.makedirs("synthetic_docs/export", exist_ok=True)

docs_index = []
for title, content in DEPT_CONTENTS:
    file_name = title + ".md"
    with open(f"synthetic_docs/export/{file_name}", "w") as f:
        f.write(f"# {title}\n\n{content}\n")
    docs_index.append({"title": title, "content": content, "file": file_name})

# Generate queries
queries = []
for title, content in DEPT_CONTENTS:
    dept = title.split("_")[0]
    
    # Extract medical terms
    terms_pat = re.compile(r'[\u4e00-\u9fff]{2,8}(?:mg|μg|g|mL|L|h|qd|bid|tid|q3w|q2w|q6m|周|月|年|mmHg|mmol|pmol|μmol|ng|U|IU|%|kg|cm)?')
    terms = list(set(terms_pat.findall(content)))
    
    # Extract drugs
    drug_pat = re.compile(r'(?:阿司匹林|替格瑞洛|肝素|阿托伐他汀|美托洛尔|培哚普利|达比加群|利伐沙班|华法林|比索洛尔|螺内酯|达格列净|恩格列净|缬沙坦|氨氯地平|司美格鲁肽|西格列汀|卡麦角林|奥曲肽|阿仑膦酸|地舒单抗|特立帕肽|奥利司他|替西帕肽|阿莫西林|克拉霉素|甲硝唑|左氧氟沙星|四环素|硫唑嘌呤|甲氨蝶呤|英夫利西单抗|阿达木单抗|维得利珠单抗|乌司奴单抗|托法替布|乌帕替尼|环孢素|呋塞米|特利加压素|利福昔明|非诺贝特|奥美拉唑|伏立康唑|两性霉素|伊曲康唑|艾沙康唑|泊沙康唑|利奈唑胺|贝达喹啉|普托马尼|莫西沙星|万古霉素|奥希替尼|阿来替尼|克唑替尼|恩曲替尼|帕博利珠单抗|阿替利珠单抗|贝伐珠单抗|卡铂|吡非尼酮|尼达尼布|奥马珠单抗|美泊利珠单抗|度普利尤单抗|福莫特罗|依洛尤单抗|依折麦布|艾多沙班|阿哌沙班)')
    drugs = list(set(drug_pat.findall(content)))
    
    if len(terms) >= 3:
        kw = terms[:5]
        queries.append({"id": f"Q_{title}_01", "query": f"{terms[0]}的{random.choice(['诊断标准','治疗方案','用药选择','注意事项','禁忌证'])}是什么", "expected_keywords": kw})
    
    if drugs:
        kw = drugs[:4] if len(drugs) >= 2 else drugs
        queries.append({"id": f"Q_{title}_02", "query": f"{drugs[0]}的{random.choice(['用法用量','起始剂量','不良反应','药物相互作用','适应人群'])}", "expected_keywords": kw})
    
    if len(terms) >= 2:
        kw = terms[:4]
        queries.append({"id": f"Q_{title}_03", "query": f"{terms[1]}的{random.choice(['检查方法','控制目标','危险因素'])}", "expected_keywords": kw})

# Add negative queries
NEGATIVE = [
    {"id":"N1","query":"孕妇可以吃布洛芬吗","expected_keywords":[]},
    {"id":"N2","query":"骨折手术后多久能走路","expected_keywords":[]},
    {"id":"N3","query":"小孩发烧怎么物理降温","expected_keywords":[]},
    {"id":"N4","query":"艾滋病抗病毒治疗用什么药","expected_keywords":[]},
    {"id":"N5","query":"精神分裂症的诊断标准是什么","expected_keywords":[]},
]
queries.extend(NEGATIVE)

with open("synthetic_docs/export/queries.json", "w") as f:
    json.dump(queries, f, ensure_ascii=False, indent=2)
with open("synthetic_docs/export/docs_index.json", "w") as f:
    json.dump(docs_index, f, ensure_ascii=False, indent=2)

print(f"Docs: {len(DEPT_CONTENTS)} ({sum(len(c) for _,c in DEPT_CONTENTS)} total chars)")
print(f"Queries: {len(queries)} ({len(queries)-5} positive + 5 negative)")
print(f"Output: synthetic_docs/export/")
