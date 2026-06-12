const pptxgen = require("pptxgenjs");
const fs = require("fs");
const path = require("path");

// 加载配置
const config = JSON.parse(fs.readFileSync(path.join(__dirname, "pptx_config.json"), "utf8"));
const COLORS = config.theme.colors;
const SHADOW = config.theme.shadow;
const FONT = config.font.primary;
const SIZES = config.font.sizes;
const LAYOUT = config.layout;

const pres = new pptxgen();
pres.layout = "LAYOUT_16x9";
pres.author = config.output.author;
pres.title = config.output.title;

// ============ 患者数据 ============
const patient = {
  name: "夏小晓",
  gender: "女性",
  age: "33岁",
  diagnosis: "小细胞肺癌（SCLC）广泛期",
  tnm: "右下肺门中央型占位，伴纵隔及双侧肺门淋巴结转移；肝转移、骨转移（T8/L2/右4肋）",
  metastasis: "肝转移（多发）、骨转移（T8、L2、右侧第4肋骨），颅脑MRI未见脑转移",
  comorbidity: "SIADH（抗利尿激素分泌异常综合征）：低钠126mmol/L、低渗透压260mOsm/kg",
  ecog: "ECOG PS 1分",
  condition: "阵发性刺激性干咳2个月，伴进行性消瘦（1月降6kg）、腰背部疼痛3周",
  smoking: "吸烟史40包年，未戒烟",
  testSummary: "NSE 125.4↑↑、Pro-GRP 2100↑↑（核心标志物）；LDH 450↑（高负荷）；SIADH：Na 126↓↓、sOsm 260↓↓",
  testDetail: "血常规：WBC 7.2×10⁹/L、HGB 112g/L↓轻度贫血\n生化：Na 126↓、Cl 92↓、LDH 450↑、ALB 36.5↓、ALT 35正常、AST 42↑轻度\n肿瘤标志物：NSE 125.4↑↑、Pro-GRP 2100↑↑、CEA 4.5正常、CYFRA21-1 2.8正常\n尿液：尿钠 45↑、尿渗透压 520↑",
  examSummary: "右下肺门5.5×4.2cm肿块，纵隔+肺门淋巴结肿大（最大2.2cm）；肝多发低密度灶（转移）；骨ECT：T8/L2/右4肋浓聚",
  pathology: "穿刺活检：小细胞肺癌。细胞小、胞浆少、核大深染、核分裂象易见、大片坏死",
  geneTesting: "无EGFR/ALK/ROS1等敏感靶点；KRAS突变+；PD-L1 TPS 15%、TMB中等；微卫星稳定",
  treatment: "待补充（尚未开始抗肿瘤治疗）",
  mdtPurpose: "明确SCLC分期及转移评估；制定综合治疗方案（化疗+免疫+放疗）；评估脑预防照射指征；评估并发症及治疗风险",
  discussionPoints: [
    "广泛期SCLC一线方案选择：化疗+免疫联合 vs 单纯化疗",
    "脑预防照射（PCI）时机：当前无脑转移，是否先行PCI",
    "骨转移放疗时机与全身治疗协调",
    "SIADH管理：限水+补钠策略与化疗协同",
    "肝转移灶局部处理必要性评估",
    "预后评估与全程管理规划"
  ]
};

const dateStr = new Date().toISOString().slice(0,10).replace(/-/g,"");

// ============ 封面页 ============
let cover = pres.addSlide();
cover.background = { color: COLORS.navy };
cover.addShape(pres.shapes.RECTANGLE, { x: 0, y: 0, w: 10, h: 0.06, fill: { color: COLORS.accent } });
cover.addText("MDT 病例讨论", { x: LAYOUT.cover.title.x, y: LAYOUT.cover.title.y, w: LAYOUT.cover.title.w, h: LAYOUT.cover.title.h, fontSize: SIZES.coverTitle, fontFace: FONT, color: COLORS.white, bold: true });
cover.addText(`${patient.name}  ·  ${patient.gender}  ·  ${patient.age}`, { x: LAYOUT.cover.patient.x, y: LAYOUT.cover.patient.y, w: LAYOUT.cover.patient.w, h: LAYOUT.cover.patient.h, fontSize: SIZES.coverSub, fontFace: FONT, color: COLORS.ice });
cover.addText(`初步诊断：${patient.diagnosis}`, { x: LAYOUT.cover.diagnosis.x, y: LAYOUT.cover.diagnosis.y, w: LAYOUT.cover.diagnosis.w, h: LAYOUT.cover.diagnosis.h, fontSize: SIZES.coverMeta, fontFace: FONT, color: COLORS.ice });
cover.addText(`${new Date().toISOString().slice(0,10)}`, { x: LAYOUT.cover.date.x, y: LAYOUT.cover.date.y, w: LAYOUT.cover.date.w, h: LAYOUT.cover.date.h, fontSize: SIZES.coverDate, fontFace: FONT, color: COLORS.gray });

// ============ 患者小结页（双卡片） ============
let slide1 = pres.addSlide();
slide1.background = { color: COLORS.cardBg };
slide1.addText("患者小结", { x: LAYOUT.pageTitle.x, y: LAYOUT.pageTitle.y, w: LAYOUT.pageTitle.w, h: LAYOUT.pageTitle.h, fontSize: SIZES.pageTitle, fontFace: FONT, color: COLORS.navy, bold: true });

// 左卡片 - 基本信息
slide1.addShape(pres.shapes.RECTANGLE, { x: LAYOUT.dualCard.left.x, y: LAYOUT.dualCard.left.y, w: LAYOUT.dualCard.left.w, h: LAYOUT.dualCard.left.h, fill: { color: COLORS.white }, shadow: SHADOW });
slide1.addText("基本信息", { x: LAYOUT.dualCard.left.x + LAYOUT.dualCard.left.textInset, y: LAYOUT.dualCard.cardTitle.y, w: LAYOUT.dualCard.left.w - 2*LAYOUT.dualCard.left.textInset, h: LAYOUT.dualCard.cardTitle.h, fontSize: SIZES.cardTitle, fontFace: FONT, color: COLORS.accent, bold: true });
slide1.addText([
  { text: `姓名：${patient.name}，${patient.gender}，${patient.age}`, options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: `诊断：${patient.diagnosis}`, options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: `ECOG评分：${patient.ecog}`, options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: `吸烟史：${patient.smoking}`, options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: `主诉：${patient.condition}`, options: { fontSize: SIZES.cardBody } },
], { x: LAYOUT.dualCard.left.x + LAYOUT.dualCard.left.textInset, y: LAYOUT.dualCard.cardBody.y, w: LAYOUT.dualCard.left.w - 2*LAYOUT.dualCard.left.textInset, h: LAYOUT.dualCard.cardBody.h, fontFace: FONT, color: COLORS.darkText, lineSpacingMultiple: 1.4 });

// 右卡片 - 分期与转移
slide1.addShape(pres.shapes.RECTANGLE, { x: LAYOUT.dualCard.right.x, y: LAYOUT.dualCard.right.y, w: LAYOUT.dualCard.right.w, h: LAYOUT.dualCard.right.h, fill: { color: COLORS.white }, shadow: SHADOW });
slide1.addText("分期与转移", { x: LAYOUT.dualCard.right.x + LAYOUT.dualCard.right.textInset, y: LAYOUT.dualCard.cardTitle.y, w: LAYOUT.dualCard.right.w - 2*LAYOUT.dualCard.right.textInset, h: LAYOUT.dualCard.cardTitle.h, fontSize: SIZES.cardTitle, fontFace: FONT, color: COLORS.orange, bold: true });
slide1.addText([
  { text: `原发灶：右下肺门5.5×4.2cm中央型占位`, options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: `淋巴结：纵隔(4R/7组)+双侧肺门多发肿大`, options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: `肝转移：多发低密度灶（最大1.8cm）`, options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: `骨转移：T8、L2、右侧第4肋骨`, options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: `脑转移：颅脑MRI未见异常（无脑转移）`, options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: `合并症：SIADH（Na 126、渗透压260）`, options: { fontSize: SIZES.cardBody } },
], { x: LAYOUT.dualCard.right.x + LAYOUT.dualCard.right.textInset, y: LAYOUT.dualCard.cardBody.y, w: LAYOUT.dualCard.right.w - 2*LAYOUT.dualCard.right.textInset, h: LAYOUT.dualCard.cardBody.h, fontFace: FONT, color: COLORS.darkText, lineSpacingMultiple: 1.4 });

// ============ 关键数据页（双卡片） ============
let slide2 = pres.addSlide();
slide2.background = { color: COLORS.cardBg };
slide2.addText("关键数据", { x: LAYOUT.pageTitle.x, y: LAYOUT.pageTitle.y, w: LAYOUT.pageTitle.w, h: LAYOUT.pageTitle.h, fontSize: SIZES.pageTitle, fontFace: FONT, color: COLORS.navy, bold: true });

// 左卡片 - 影像与病理
slide2.addShape(pres.shapes.RECTANGLE, { x: LAYOUT.dualCard.left.x, y: LAYOUT.dualCard.left.y, w: LAYOUT.dualCard.left.w, h: LAYOUT.dualCard.left.h, fill: { color: COLORS.white }, shadow: SHADOW });
slide2.addText("影像与病理", { x: LAYOUT.dualCard.left.x + LAYOUT.dualCard.left.textInset, y: LAYOUT.dualCard.cardTitle.y, w: LAYOUT.dualCard.left.w - 2*LAYOUT.dualCard.left.textInset, h: LAYOUT.dualCard.cardTitle.h, fontSize: SIZES.cardTitle, fontFace: FONT, color: COLORS.accent, bold: true });
slide2.addText([
  { text: "CT：右下肺门中央型占位，纵隔+肺门淋巴结肿大，肝多发低密度灶（转移）", options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: "骨ECT：T8/L2/右4肋异常浓聚（骨转移）", options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: "颅脑MRI：未见异常强化灶", options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: "病理：穿刺活检确诊小细胞肺癌", options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: "镜下：细胞小、胞浆少、核大深染、核分裂象易见", options: { fontSize: SIZES.cardBody } },
], { x: LAYOUT.dualCard.left.x + LAYOUT.dualCard.left.textInset, y: LAYOUT.dualCard.cardBody.y, w: LAYOUT.dualCard.left.w - 2*LAYOUT.dualCard.left.textInset, h: LAYOUT.dualCard.cardBody.h, fontFace: FONT, color: COLORS.darkText, lineSpacingMultiple: 1.4 });

// 右卡片 - 检验与基因
slide2.addShape(pres.shapes.RECTANGLE, { x: LAYOUT.dualCard.right.x, y: LAYOUT.dualCard.right.y, w: LAYOUT.dualCard.right.w, h: LAYOUT.dualCard.right.h, fill: { color: COLORS.white }, shadow: SHADOW });
slide2.addText("检验与基因", { x: LAYOUT.dualCard.right.x + LAYOUT.dualCard.right.textInset, y: LAYOUT.dualCard.cardTitle.y, w: LAYOUT.dualCard.right.w - 2*LAYOUT.dualCard.right.textInset, h: LAYOUT.dualCard.cardTitle.h, fontSize: SIZES.cardTitle, fontFace: FONT, color: COLORS.orange, bold: true });
slide2.addText([
  { text: "NSE 125.4↑↑、Pro-GRP 2100↑↑（SCLC核心标志物）", options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: "LDH 450↑（肿瘤高负荷）", options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: "SIADH：Na 126↓↓、渗透压260↓↓、尿钠45↑", options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: "基因检测：无敏感靶点；KRAS突变+；PD-L1 TPS 15%", options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: "免疫：TMB中等、微卫星稳定，不适合免疫单药优先", options: { fontSize: SIZES.cardBody } },
], { x: LAYOUT.dualCard.right.x + LAYOUT.dualCard.right.textInset, y: LAYOUT.dualCard.cardBody.y, w: LAYOUT.dualCard.right.w - 2*LAYOUT.dualCard.right.textInset, h: LAYOUT.dualCard.cardBody.h, fontFace: FONT, color: COLORS.darkText, lineSpacingMultiple: 1.4 });

// ============ 治疗情况页（单卡片） ============
let slide3 = pres.addSlide();
slide3.background = { color: COLORS.cardBg };
slide3.addText("治疗情况", { x: LAYOUT.pageTitle.x, y: LAYOUT.pageTitle.y, w: LAYOUT.pageTitle.w, h: LAYOUT.pageTitle.h, fontSize: SIZES.pageTitle, fontFace: FONT, color: COLORS.navy, bold: true });

slide3.addShape(pres.shapes.RECTANGLE, { x: LAYOUT.singleCard.rect.x, y: LAYOUT.singleCard.rect.y, w: LAYOUT.singleCard.rect.w, h: LAYOUT.singleCard.rect.h, fill: { color: COLORS.white }, shadow: SHADOW });
slide3.addText("当前状态", { x: LAYOUT.singleCard.rect.x + LAYOUT.singleCard.rect.textInset, y: LAYOUT.singleCard.cardTitle.y, w: LAYOUT.singleCard.rect.w - 2*LAYOUT.singleCard.rect.textInset, h: LAYOUT.singleCard.cardTitle.h, fontSize: SIZES.cardTitle, fontFace: FONT, color: COLORS.accent, bold: true });
slide3.addText([
  { text: "当前方案：", options: { breakLine: true, fontSize: SIZES.cardBody, bold: true } },
  { text: "尚未开始抗肿瘤治疗，待MDT讨论确定方案", options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: "MDT目的：", options: { breakLine: true, fontSize: SIZES.cardBody, bold: true } },
  { text: "明确SCLC分期及转移评估", options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: "制定综合治疗方案（化疗+免疫+放疗）", options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: "评估脑预防照射（PCI）指征", options: { breakLine: true, fontSize: SIZES.cardBody } },
  { text: "评估SIADH等并发症管理策略", options: { fontSize: SIZES.cardBody } },
], { x: LAYOUT.singleCard.rect.x + LAYOUT.singleCard.rect.textInset, y: LAYOUT.singleCard.cardBody.y, w: LAYOUT.singleCard.rect.w - 2*LAYOUT.singleCard.rect.textInset, h: LAYOUT.singleCard.cardBody.h, fontFace: FONT, color: COLORS.darkText, lineSpacingMultiple: 1.4 });

// ============ 重点摘要页（三列卡片） ============
let slide4 = pres.addSlide();
slide4.background = { color: COLORS.navy };
slide4.addText("重点摘要", { x: LAYOUT.pageTitle.x, y: LAYOUT.pageTitle.y, w: LAYOUT.pageTitle.w, h: LAYOUT.pageTitle.h, fontSize: SIZES.pageTitle, fontFace: FONT, color: COLORS.white, bold: true });

const summaryCards = [
  {
    title: "诊断要点",
    color: COLORS.accent,
    items: [
      "病理确诊：小细胞肺癌",
      "分期：广泛期（ES）",
      "肝转移+骨转移",
      "NSE/Pro-GRP显著升高",
      "SIADH（低钠综合征）"
    ]
  },
  {
    title: "关键发现",
    color: COLORS.orange,
    items: [
      "无敏感驱动基因突变",
      "KRAS突变+、PD-L1 15%",
      "TMB中等、微卫星稳定",
      "颅脑MRI无脑转移",
      "ECOG 1分，体能尚可"
    ]
  },
  {
    title: "待讨论事项",
    color: COLORS.green,
    items: [
      "一线方案：化疗+免疫？",
      "PCI时机与指征",
      "骨转移放疗协调",
      "SIADH管理策略",
      "肝转移局部处理"
    ]
  }
];

const cardPositions = LAYOUT.summaryCards.positions;
const cardW = LAYOUT.summaryCards.width;
const cardH = LAYOUT.summaryCards.height;

summaryCards.forEach((card, i) => {
  const xPos = cardPositions[i];
  slide4.addShape(pres.shapes.RECTANGLE, { x: xPos, y: 1.1, w: cardW, h: cardH, fill: { color: COLORS.white }, shadow: SHADOW });
  slide4.addShape(pres.shapes.RECTANGLE, { x: xPos, y: 1.1, w: LAYOUT.summaryCards.barWidth, h: cardH, fill: { color: card.color } });
  slide4.addText(card.title, { x: xPos + LAYOUT.summaryCards.textInset, y: LAYOUT.summaryCards.cardTitle.y, w: cardW - 2*LAYOUT.summaryCards.textInset, h: LAYOUT.summaryCards.cardTitle.h, fontSize: SIZES.cardTitle, fontFace: FONT, color: card.color, bold: true });
  slide4.addText(
    card.items.map((item, j) => ({ text: item, options: { bullet: true, breakLine: j < card.items.length - 1, fontSize: SIZES.cardBody } })),
    { x: xPos + LAYOUT.summaryCards.textInset, y: LAYOUT.summaryCards.cardBody.y, w: cardW - 2*LAYOUT.summaryCards.textInset, h: LAYOUT.summaryCards.cardBody.h, fontFace: FONT, color: COLORS.darkText, lineSpacingMultiple: 1.4 }
  );
});

// ============ 附录页1：检验详情 ============
let appendix1 = pres.addSlide();
appendix1.background = { color: COLORS.cardBg };
appendix1.addText("附录 · 检验详情(1/2)", { x: LAYOUT.pageTitle.x, y: LAYOUT.pageTitle.y, w: LAYOUT.pageTitle.w, h: LAYOUT.pageTitle.h, fontSize: SIZES.pageTitle, fontFace: FONT, color: COLORS.navy, bold: true });

appendix1.addShape(pres.shapes.RECTANGLE, { x: 0.6, y: 1.1, w: 4.2, h: 4.1, fill: { color: COLORS.white }, shadow: SHADOW });
appendix1.addText("肿瘤标志物", { x: 0.83, y: 1.24, w: 3.74, h: 0.4, fontSize: SIZES.cardTitle, fontFace: FONT, color: COLORS.accent, bold: true });
appendix1.addText([
  { text: "NSE: 125.4 ng/mL ↑↑ (正常<16.3)", options: { breakLine: true, fontSize: SIZES.appendixBody } },
  { text: "Pro-GRP: 2100 pg/mL ↑↑ (正常<65)", options: { breakLine: true, fontSize: SIZES.appendixBody } },
  { text: "CEA: 4.5 ng/mL (正常)", options: { breakLine: true, fontSize: SIZES.appendixBody } },
  { text: "CYFRA21-1: 2.8 ng/mL (正常)", options: { fontSize: SIZES.appendixBody } },
], { x: 0.83, y: 1.66, w: 3.74, h: 3.4, fontFace: FONT, color: COLORS.darkText, lineSpacingMultiple: 1.3 });

appendix1.addShape(pres.shapes.RECTANGLE, { x: 5.2, y: 1.1, w: 4.2, h: 4.1, fill: { color: COLORS.white }, shadow: SHADOW });
appendix1.addText("生化+电解质", { x: 5.43, y: 1.24, w: 3.74, h: 0.4, fontSize: SIZES.cardTitle, fontFace: FONT, color: COLORS.orange, bold: true });
appendix1.addText([
  { text: "Na 126↓↓ | Cl 92↓ | sOsm 260↓↓", options: { breakLine: true, fontSize: SIZES.appendixBody } },
  { text: "K 4.12 | LDH 450↑ | ALB 36.5↓", options: { breakLine: true, fontSize: SIZES.appendixBody } },
  { text: "ALT 35 | AST 42↑轻 | Cr 75正常", options: { breakLine: true, fontSize: SIZES.appendixBody } },
  { text: "尿钠45↑ | 尿渗透压520↑", options: { fontSize: SIZES.appendixBody } },
], { x: 5.43, y: 1.66, w: 3.74, h: 3.4, fontFace: FONT, color: COLORS.darkText, lineSpacingMultiple: 1.3 });

// ============ 附录页2：基因检测 ============
let appendix2 = pres.addSlide();
appendix2.background = { color: COLORS.cardBg };
appendix2.addText("附录 · 基因检测(2/2)", { x: LAYOUT.pageTitle.x, y: LAYOUT.pageTitle.y, w: LAYOUT.pageTitle.w, h: LAYOUT.pageTitle.h, fontSize: SIZES.pageTitle, fontFace: FONT, color: COLORS.navy, bold: true });

appendix2.addShape(pres.shapes.RECTANGLE, { x: 0.6, y: 1.1, w: 4.2, h: 4.1, fill: { color: COLORS.white }, shadow: SHADOW });
appendix2.addText("驱动基因", { x: 0.83, y: 1.24, w: 3.74, h: 0.4, fontSize: SIZES.cardTitle, fontFace: FONT, color: COLORS.accent, bold: true });
appendix2.addText([
  { text: "EGFR/ALK/ROS1/RET/MET/BRAF/NTRK: 均阴性", options: { breakLine: true, fontSize: SIZES.appendixBody } },
  { text: "无可用药敏感靶点", options: { breakLine: true, fontSize: SIZES.appendixBody } },
  { text: "KRAS突变阳性", options: { breakLine: true, fontSize: SIZES.appendixBody } },
  { text: "不适合常规靶向单药治疗", options: { fontSize: SIZES.appendixBody } },
], { x: 0.83, y: 1.66, w: 3.74, h: 3.4, fontFace: FONT, color: COLORS.darkText, lineSpacingMultiple: 1.3 });

appendix2.addShape(pres.shapes.RECTANGLE, { x: 5.2, y: 1.1, w: 4.2, h: 4.1, fill: { color: COLORS.white }, shadow: SHADOW });
appendix2.addText("免疫标志物", { x: 5.43, y: 1.24, w: 3.74, h: 0.4, fontSize: SIZES.cardTitle, fontFace: FONT, color: COLORS.green, bold: true });
appendix2.addText([
  { text: "PD-L1 TPS: 15%", options: { breakLine: true, fontSize: SIZES.appendixBody } },
  { text: "TMB: 中等", options: { breakLine: true, fontSize: SIZES.appendixBody } },
  { text: "微卫星: 稳定（MSS）", options: { breakLine: true, fontSize: SIZES.appendixBody } },
  { text: "建议：化疗+PD-1/PD-L1抑制剂联合", options: { breakLine: true, fontSize: SIZES.appendixBody } },
  { text: "不适合泛瘤种免疫单药优先方案", options: { fontSize: SIZES.appendixBody } },
], { x: 5.43, y: 1.66, w: 3.74, h: 3.4, fontFace: FONT, color: COLORS.darkText, lineSpacingMultiple: 1.3 });

// ============ 写入备注 ============
// 封面页备注：原始病情摘要
cover.addNotes(`【病情摘要原文】\n${patient.condition}\n\n【吸烟史】${patient.smoking}\n\n【MDT目的原文】\n${patient.mdtPurpose}`);

// 患者小结备注：详细转移描述
slide1.addNotes(`【分期详情】\n${patient.tnm}\n\n【转移详情】\n${patient.metastasis}\n\n【合并症】\n${patient.comorbidity}`);

// 关键数据备注：完整检验原文
slide2.addNotes(`【检验结果原文】\n${patient.testDetail}\n\n【病理原文】\n${patient.pathology}\n\n【基因检测原文】\n${patient.geneTesting}`);

// ============ 输出文件 ============
const outputPath = path.join(__dirname, `MDT_病例讨论_${dateStr}.pptx`);
pres.writeFile({ fileName: outputPath }).then(() => {
  console.log(`PPT生成成功: ${outputPath}`);
}).catch(err => {
  console.error(`PPT生成失败: ${err.message}`);
});