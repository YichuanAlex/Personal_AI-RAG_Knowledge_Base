#!/usr/bin/env node
/**
 * MDT 病例讨论 PPT 生成器 (预编译脚本)
 *
 * 用法: node generate_pptx.js --data <patient-data.json> [--output <dir>]
 *
 * 配置来自 ../pptx_config.json，患者数据以 JSON 文件传入。
 * 本脚本预编码了所有布局逻辑，避免 LLM 每次动态生成代码。
 */

const { execSync } = require("child_process");
const path = require("path");
const fs = require("fs");

// 解析全局 node_modules 路径（兼容 npm install -g pptxgenjs）
const globalNodeModules = (() => {
  try { return execSync("npm root -g", { encoding: "utf-8" }).trim(); } catch (_) { return null; }
})();
if (globalNodeModules) module.paths.push(globalNodeModules);

const pptxgen = require("pptxgenjs");

// ============================================================
// 1. 配置加载
// ============================================================

const configPath = path.join(__dirname, "..", "pptx_config.json");
const config = JSON.parse(fs.readFileSync(configPath, "utf-8"));

const FONT = config.font.primary;
const C = config.theme.colors;
const SHADOW = config.theme.shadow;
const FS = config.font.sizes;
const L = config.layout;
const LIMITS = config.contentLimits;
const APPENDIX = config.appendix;

// ============================================================
// 2. CLI 参数解析
// ============================================================

function parseArgs(argv) {
  const args = {};
  for (let i = 0; i < argv.length; i++) {
    if (argv[i] === "--data" && argv[i + 1]) args.dataFile = argv[++i];
    else if (argv[i] === "--output" && argv[i + 1]) args.outputDir = argv[++i];
  }
  return args;
}

const cli = parseArgs(process.argv.slice(2));
if (!cli.dataFile) {
  console.error("用法: node generate_pptx.js --data <patient-data.json> [--output <dir>]");
  process.exit(1);
}

// ============================================================
// 3. 数据加载
// ============================================================

let inputData;
try {
  inputData = JSON.parse(fs.readFileSync(cli.dataFile, "utf-8"));
} catch (parseErr) {
  console.error("\n❌ JSON 解析失败！");
  console.error("文件: " + cli.dataFile);
  console.error("错误: " + parseErr.message);
  console.error("\n常见问题:");
  console.error("  1. JSON 字符串内使用了中文引号 \"\" → 改为英文双引号 \"\" 或转义 \\\"");
  console.error("  2. 字符串未用英文双引号包裹 → 确保所有字符串用 \" 包裹");
  console.error("  3. 特殊字符未转义 → 引号用 \\\"，反斜杠用 \\，换行用 \\n");
  console.error("\n请检查输入 JSON 文件格式后重新运行。");
  process.exit(1);
}
const patients = inputData.patients || [];
const generateDate = inputData.generateDate || new Date().toISOString().slice(0, 10);
const projectRoot = path.resolve(path.dirname(config.output.directory));
const candidateDir = path.resolve(cli.outputDir || inputData.outputDir || config.output.directory);
const rel = path.relative(projectRoot, candidateDir);
const isWithinProject = rel !== "" && !rel.startsWith("..") && !path.isAbsolute(rel);
const outDir = isWithinProject ? candidateDir : config.output.directory;
if (!isWithinProject) {
  console.warn(`[WARNING] Output path "${cli.outputDir || inputData.outputDir}" is outside project workspace. Falling back to: ${config.output.directory}`);
}

if (!fs.existsSync(outDir)) fs.mkdirSync(outDir, { recursive: true });

const dateCompact = generateDate.replace(/-/g, "");
const fileName = (config.output.filenamePattern || "MDT_病例讨论_{YYYYMMDD}.pptx").replace("{YYYYMMDD}", dateCompact);
const fullOutputPath = path.join(outDir, fileName);

// ============================================================
// 4. 辅助函数
// ============================================================

/** 安全取值，缺失时返回默认值 */
function s(val, fallback) {
  if (val === null || val === undefined || val === "") return fallback;
  return val;
}

/** 将长文本按 maxLines 和 maxCharsPerLine 拆分为多页 */
function splitTextLines(text, maxLines, maxCharsPerLine) {
  const pages = [];
  let remaining = text;
  while (remaining.length > 0) {
    const pageLines = [];
    let current = remaining;
    for (let i = 0; i < maxLines && current.length > 0; i++) {
      if (current.length <= maxCharsPerLine) {
        pageLines.push(current);
        current = "";
      } else {
        // 尽量在标点处断行
        let cut = maxCharsPerLine;
        for (let j = maxCharsPerLine; j > maxCharsPerLine - 15 && j > 0; j--) {
          if (/[，。；、！？\n,.;!?]/.test(current[j - 1])) { cut = j; break; }
        }
        pageLines.push(current.slice(0, cut));
        current = current.slice(cut);
      }
    }
    pages.push(pageLines);
    remaining = current;
  }
  return pages;
}

/** 估算文本数组的总字符数 */
function estimateChars(items) {
  if (!items || !Array.isArray(items)) return 0;
  return items.reduce((sum, it) => {
    if (typeof it === "string") return sum + it.length;
    if (it && typeof it.text === "string") return sum + it.text.length + (it.options?.bullet ? 2 : 0);
    return sum;
  }, 0);
}

/** 从 items 数组中拆分出前 N 条和后缀 */
function splitItems(items, maxItems) {
  if (!items || items.length <= maxItems) return { head: items || [], rest: [] };
  return { head: items.slice(0, maxItems), rest: items.slice(maxItems) };
}

/** 格式化 key: value 行 */
function kv(key, value, opts) {
  return { text: `${key}：${s(value, "待补充")}`, options: { fontSize: FS.cardBody, ...opts } };
}

/** 构建 PptxGenJS 文本数组，行间加 breakLine */
function buildTextArray(lines, baseFontSize) {
  const fs = baseFontSize || FS.cardBody;
  return lines.map((line, i) => {
    if (typeof line === "string") {
      return { text: line, options: { breakLine: i < lines.length - 1, fontSize: fs } };
    }
    return { ...line, options: { ...line.options, breakLine: i < lines.length - 1 } };
  });
}

/** 估算文本在卡片中需要的行数（用于溢出检测） */
function estimateLines(items, avgCharsPerLine) {
  if (!items || !Array.isArray(items)) return 0;
  const charsPerLine = avgCharsPerLine || 22; // 默认值基于双卡片布局（每行22字符）
  let totalLines = 0;
  items.forEach(item => {
    if (typeof item === "string") {
      totalLines += Math.ceil(item.length / charsPerLine);
    } else if (item && item.text) {
      totalLines += Math.ceil(item.text.length / charsPerLine);
    }
  });
  return totalLines;
}

/** 检测内容是否会溢出卡片，返回需要拆分的数量 */
function checkOverflow(items, maxLines, avgCharsPerLine) {
  const estimatedLines = estimateLines(items, avgCharsPerLine);
  return {
    willOverflow: estimatedLines > maxLines,
    estimatedLines,
    overflowLines: estimatedLines - maxLines
  };
}

/** 将内容拆分为多页，每页不超过maxLines */
function splitContentByLines(items, maxLines, avgCharsPerLine) {
  const pages = [];
  let currentPage = [];
  let currentLines = 0;
  const charsPerLine = avgCharsPerLine || 22; // 默认值基于双卡片布局（每行22字符）

  items.forEach(item => {
    const itemLines = typeof item === "string" 
      ? Math.ceil(item.length / charsPerLine)
      : (item && item.text ? Math.ceil(item.text.length / charsPerLine) : 1);
    
    if (currentLines + itemLines > maxLines && currentPage.length > 0) {
      pages.push(currentPage);
      currentPage = [];
      currentLines = 0;
    }
    
    currentPage.push(item);
    currentLines += itemLines;
  });

  if (currentPage.length > 0) {
    pages.push(currentPage);
  }

  return pages;
}

// ============================================================
// 5. 通用 Slide 构建函数
// ============================================================

/** 白色背景 + 页标题 */
function addPageTitle(slide, title) {
  slide.background = { color: C.cardBg };
  const t = L.pageTitle;
  slide.addText(title, { x: t.x, y: t.y, w: t.w, h: t.h, fontSize: FS.pageTitle, fontFace: FONT, color: C.navy, bold: true });
}

/** 双卡片 Slide（支持内容溢出自动拆页） */
function addDualCardSlide(pres, pageTitle, leftTitle, leftItems, leftAccentColor, rightTitle, rightItems, rightAccentColor) {
  const lc = L.dualCard;
  // 精确计算：内容区域高度3.15英寸，每行高度13pt*1.4/72≈0.25英寸，理论12行，安全边距取9行
  // 双卡片宽度4.2英寸，减去边距约3.9英寸，13pt中文字符宽度约0.18英寸，每行约22字符
  const maxLines = 9;
  const charsPerLine = 22;

  // 检测左右卡片是否溢出
  const leftOverflow = checkOverflow(leftItems, maxLines, charsPerLine);
  const rightOverflow = checkOverflow(rightItems, maxLines, charsPerLine);

  // 如果任一卡片溢出，拆分内容
  if (leftOverflow.willOverflow || rightOverflow.willOverflow) {
    const leftPages = leftOverflow.willOverflow 
      ? splitContentByLines(leftItems, maxLines, charsPerLine) 
      : [leftItems];
    const rightPages = rightOverflow.willOverflow 
      ? splitContentByLines(rightItems, maxLines, charsPerLine) 
      : [rightItems];

    // 生成多页
    const totalPages = Math.max(leftPages.length, rightPages.length);
    for (let p = 0; p < totalPages; p++) {
      const slide = pres.addSlide();
      addPageTitle(slide, p === 0 ? pageTitle : pageTitle + "（续" + (p + 1) + "）");

      const leftContent = leftPages[p] || [{ text: "（续见前页）", options: { fontSize: FS.cardBody, color: C.gray } }];
      const rightContent = rightPages[p] || [{ text: "（续见前页）", options: { fontSize: FS.cardBody, color: C.gray } }];

      const makeCard = (cardX, titleX, bodyX, cardW, title, items, accentColor) => {
        slide.addShape(pres.shapes.RECTANGLE, { x: cardX, y: lc.left.y, w: cardW, h: lc.left.h, fill: { color: C.white }, line: { color: "E0E0E0", width: 0.5 } });
        slide.addShape(pres.shapes.RECTANGLE, { x: cardX, y: lc.left.y, w: 0.06, h: lc.left.h, fill: { color: accentColor } });
        slide.addText(title, { x: titleX, y: lc.cardTitle.y, w: cardW - lc.left.textInset - 0.06, h: lc.cardTitle.h, fontSize: FS.cardTitle, fontFace: FONT, color: accentColor, bold: true });

        const textItems = (items || []).map((item, i) => {
          if (typeof item === "string") return { text: item, options: { breakLine: i < items.length - 1, fontSize: FS.cardBody } };
          return { ...item, options: { ...item.options, breakLine: i < items.length - 1 } };
        });
        slide.addText(textItems, { x: bodyX, y: lc.cardBody.y, w: cardW - lc.left.textInset - 0.06, h: lc.cardBody.h, fontFace: FONT, color: C.darkText, lineSpacingMultiple: config.font.paragraph.lineSpacingMultiple, valign: "top" });
      };

      const insetX = lc.left.x + lc.left.textInset;
      makeCard(lc.left.x, insetX, insetX, lc.left.w, leftTitle, leftContent, leftAccentColor || C.accent);

      const rInsetX = lc.right.x + lc.right.textInset;
      makeCard(lc.right.x, rInsetX, rInsetX, lc.right.w, rightTitle, rightContent, rightAccentColor || C.orange);
    }
    return; // 已生成多页，直接返回
  }

  // 正常情况：单页
  const slide = pres.addSlide();
  addPageTitle(slide, pageTitle);

  const makeCard = (cardX, titleX, bodyX, cardW, title, items, accentColor) => {
    slide.addShape(pres.shapes.RECTANGLE, { x: cardX, y: lc.left.y, w: cardW, h: lc.left.h, fill: { color: C.white }, line: { color: "E0E0E0", width: 0.5 } });
    slide.addShape(pres.shapes.RECTANGLE, { x: cardX, y: lc.left.y, w: 0.06, h: lc.left.h, fill: { color: accentColor } });
    slide.addText(title, { x: titleX, y: lc.cardTitle.y, w: cardW - lc.left.textInset - 0.06, h: lc.cardTitle.h, fontSize: FS.cardTitle, fontFace: FONT, color: accentColor, bold: true });

    const textItems = (items || []).map((item, i) => {
      if (typeof item === "string") return { text: item, options: { breakLine: i < items.length - 1, fontSize: FS.cardBody } };
      return { ...item, options: { ...item.options, breakLine: i < items.length - 1 } };
    });
    slide.addText(textItems, { x: bodyX, y: lc.cardBody.y, w: cardW - lc.left.textInset - 0.06, h: lc.cardBody.h, fontFace: FONT, color: C.darkText, lineSpacingMultiple: config.font.paragraph.lineSpacingMultiple, valign: "top" });
  };

  const insetX = lc.left.x + lc.left.textInset;
  makeCard(lc.left.x, insetX, insetX, lc.left.w, leftTitle, leftItems, leftAccentColor || C.accent);

  const rInsetX = lc.right.x + lc.right.textInset;
  makeCard(lc.right.x, rInsetX, rInsetX, lc.right.w, rightTitle, rightItems, rightAccentColor || C.orange);

  return slide;
}

/** 单卡片 Slide（宽卡片，支持溢出检测） */
function addSingleCardSlide(pres, pageTitle, cardTitle, items, accentColor) {
  const sc = L.singleCard;
  // 精确计算：内容区域高度3.15英寸，每行高度13pt*1.4/72≈0.25英寸，理论12行，安全边距取9行
  // 单卡片宽度8.8英寸，减去边距约8.4英寸，13pt中文字符宽度约0.18英寸，每行约47字符
  const maxLines = 9;
  const charsPerLine = 47;

  // 检测溢出
  const overflow = checkOverflow(items, maxLines, charsPerLine);

  if (overflow.willOverflow) {
    // 拆分内容为多页
    const pages = splitContentByLines(items, maxLines, charsPerLine);
    
    pages.forEach((pageItems, p) => {
      const slide = pres.addSlide();
      addPageTitle(slide, p === 0 ? pageTitle : pageTitle + "（续" + (p + 1) + "）");

      slide.addShape(pres.shapes.RECTANGLE, { x: sc.rect.x, y: sc.rect.y, w: sc.rect.w, h: sc.rect.h, fill: { color: C.white }, line: { color: "E0E0E0", width: 0.5 } });
      slide.addShape(pres.shapes.RECTANGLE, { x: sc.rect.x, y: sc.rect.y, w: 0.06, h: sc.rect.h, fill: { color: accentColor || C.accent } });

      const insetX = sc.rect.x + sc.rect.textInset;
      slide.addText(p === 0 ? cardTitle : cardTitle + "（续）", { x: insetX, y: sc.cardTitle.y, w: sc.rect.w - sc.rect.textInset - 0.06, h: sc.cardTitle.h, fontSize: FS.cardTitle, fontFace: FONT, color: accentColor || C.accent, bold: true });

      const textItems = buildTextArray(pageItems, FS.cardBody);
      slide.addText(textItems, { x: insetX, y: sc.cardBody.y, w: sc.rect.w - sc.rect.textInset - 0.06, h: sc.cardBody.h, fontFace: FONT, color: C.darkText, lineSpacingMultiple: config.font.paragraph.lineSpacingMultiple, valign: "top" });
    });
    return;
  }

  // 正常情况：单页
  const slide = pres.addSlide();
  addPageTitle(slide, pageTitle);

  slide.addShape(pres.shapes.RECTANGLE, { x: sc.rect.x, y: sc.rect.y, w: sc.rect.w, h: sc.rect.h, fill: { color: C.white }, line: { color: "E0E0E0", width: 0.5 } });
  slide.addShape(pres.shapes.RECTANGLE, { x: sc.rect.x, y: sc.rect.y, w: 0.06, h: sc.rect.h, fill: { color: accentColor || C.accent } });

  const insetX = sc.rect.x + sc.rect.textInset;
  slide.addText(cardTitle, { x: insetX, y: sc.cardTitle.y, w: sc.rect.w - sc.rect.textInset - 0.06, h: sc.cardTitle.h, fontSize: FS.cardTitle, fontFace: FONT, color: accentColor || C.accent, bold: true });

  const textItems = buildTextArray(items, FS.cardBody);
  slide.addText(textItems, { x: insetX, y: sc.cardBody.y, w: sc.rect.w - sc.rect.textInset - 0.06, h: sc.cardBody.h, fontFace: FONT, color: C.darkText, lineSpacingMultiple: config.font.paragraph.lineSpacingMultiple, valign: "top" });

  return slide;
}

/** 三列卡片 Slide（深色背景，支持溢出检测） */
function addTripleCardSlide(pres, pageTitle, cards, isDark) {
  const bgColor = isDark ? C.navy : C.cardBg;
  const titleColor = isDark ? C.white : C.navy;
  const sc = L.summaryCards;
  // 精确计算：内容区域高度3.15英寸，每行高度12pt*1.4/72≈0.23英寸，理论13行，安全边距取8行
  // 三列卡片宽度2.7英寸，减去边距约2.4英寸，12pt中文字符宽度约0.17英寸，每行约14字符
  const maxLines = 8;
  const charsPerLine = 14;

  // 检测是否有卡片溢出
  const overflowCards = cards.map(card => ({
    ...card,
    overflow: checkOverflow(card.items, maxLines, charsPerLine)
  }));

  const hasOverflow = overflowCards.some(c => c.overflow.willOverflow);

  if (hasOverflow) {
    // 有溢出时，拆分卡片内容
    const splitCards = overflowCards.map(card => ({
      ...card,
      pages: card.overflow.willOverflow 
        ? splitContentByLines(card.items, maxLines, charsPerLine) 
        : [card.items]
    }));

    const maxPages = Math.max(...splitCards.map(c => c.pages.length));

    for (let p = 0; p < maxPages; p++) {
      const slide = pres.addSlide();
      slide.background = { color: bgColor };
      const t = L.pageTitle;
      slide.addText(p === 0 ? pageTitle : pageTitle + "（续" + (p + 1) + "）", { x: t.x, y: t.y, w: t.w, h: t.h, fontSize: FS.pageTitle, fontFace: FONT, color: titleColor, bold: true });

      splitCards.forEach((card, i) => {
        const xp = sc.positions[i] || (0.6 + i * 3.1);
        const pageItems = card.pages[p] || [{ text: "（续见前页）", options: { fontSize: FS.cardBody - 1, color: C.gray } }];

        slide.addShape(pres.shapes.RECTANGLE, { x: xp, y: 1.1, w: sc.width, h: sc.height, fill: { color: C.white }, line: { color: "E0E0E0", width: 0.5 } });
        slide.addShape(pres.shapes.RECTANGLE, { x: xp, y: 1.1, w: sc.barWidth, h: sc.height, fill: { color: card.color || C.accent } });

        const tx = xp + sc.textInset;
        slide.addText(card.title, { x: tx, y: sc.cardTitle.y, w: sc.width - sc.textInset - sc.barWidth, h: sc.cardTitle.h, fontSize: FS.cardTitle, fontFace: FONT, color: card.color || C.accent, bold: true });

        const items = (pageItems || []).map((item, j) => {
          if (typeof item === "string") return { text: item, options: { bullet: true, breakLine: j < pageItems.length - 1, fontSize: FS.cardBody - 1 } };
          return { ...item, options: { ...item.options, bullet: item.options?.bullet !== false, breakLine: j < pageItems.length - 1 } };
        });
        slide.addText(items, { x: tx, y: sc.cardBody.y, w: sc.width - sc.textInset - sc.barWidth, h: sc.cardBody.h, fontFace: FONT, color: C.darkText, lineSpacingMultiple: config.font.paragraph.lineSpacingMultiple, valign: "top" });
      });
    }
    return;
  }

  // 正常情况：单页
  const slide = pres.addSlide();
  slide.background = { color: bgColor };
  const t = L.pageTitle;
  slide.addText(pageTitle, { x: t.x, y: t.y, w: t.w, h: t.h, fontSize: FS.pageTitle, fontFace: FONT, color: titleColor, bold: true });

  cards.forEach((card, i) => {
    const xp = sc.positions[i] || (0.6 + i * 3.1);
    slide.addShape(pres.shapes.RECTANGLE, { x: xp, y: 1.1, w: sc.width, h: sc.height, fill: { color: C.white }, line: { color: "E0E0E0", width: 0.5 } });
    slide.addShape(pres.shapes.RECTANGLE, { x: xp, y: 1.1, w: sc.barWidth, h: sc.height, fill: { color: card.color || C.accent } });

    const tx = xp + sc.textInset;
    slide.addText(card.title, { x: tx, y: sc.cardTitle.y, w: sc.width - sc.textInset - sc.barWidth, h: sc.cardTitle.h, fontSize: FS.cardTitle, fontFace: FONT, color: card.color || C.accent, bold: true });

    const items = (card.items || []).map((item, j) => {
      if (typeof item === "string") return { text: item, options: { bullet: true, breakLine: j < card.items.length - 1, fontSize: FS.cardBody - 1 } };
      return { ...item, options: { ...item.options, bullet: item.options?.bullet !== false, breakLine: j < card.items.length - 1 } };
    });
    slide.addText(items, { x: tx, y: sc.cardBody.y, w: sc.width - sc.textInset - sc.barWidth, h: sc.cardBody.h, fontFace: FONT, color: C.darkText, lineSpacingMultiple: config.font.paragraph.lineSpacingMultiple, valign: "top" });
  });

  return slide;
}

// ============================================================
// 6. 各页面构建函数
// ============================================================

/** 封面页 */
function buildCover(pres, patient, patientIndex, totalPatients) {
  const slide = pres.addSlide();
  slide.background = { color: C.navy };
  slide.addShape(pres.shapes.RECTANGLE, { x: 0, y: 0, w: 10, h: 0.06, fill: { color: C.accent } });

  const cov = L.cover;
  slide.addText("MDT 病例讨论", { ...cov.title, fontSize: FS.coverTitle, fontFace: FONT, color: C.white, bold: true });

  const patientLine = `${s(patient.name, "未知患者")}  ·  ${s(patient.gender, "—")}  ·  ${patient.age != null ? patient.age + "岁" : "—"}`;
  slide.addText(patientLine, { ...cov.patient, fontSize: FS.coverSub, fontFace: FONT, color: C.ice });

  // 诊断行
  if (patient.diagnosis) {
    const diagText = [patient.diagnosis];
    if (patient.tnmStage) diagText.push(patient.tnmStage);
    slide.addText(diagText.join(" · "), { ...cov.diagnosis, fontSize: FS.coverMeta, fontFace: FONT, color: C.ice });
  }

  // 日期 + 病例序号
  slide.addText(`${generateDate}  |  病例 ${patientIndex + 1}/${totalPatients}`, { ...cov.date, fontSize: FS.coverDate, fontFace: FONT, color: C.gray });

  // 专家信息
  const expertParts = [];
  if (patient.chiefExpert) expertParts.push(`首席专家：${patient.chiefExpert}`);
  if (patient.participants) expertParts.push(`参诊：${patient.participants}`);
  if (expertParts.length > 0) {
    slide.addText(expertParts.join("  "), { x: 0.6, y: 4.7, w: 8.8, h: 0.4, fontSize: 12, fontFace: FONT, color: C.gray });
  }

  return slide;
}

/** 患者小结 */
function buildPatientSummary(pres, patient) {
  const leftItems = [
    kv("姓名", patient.name, { bold: true, fontSize: FS.cardBody }),
    kv("性别/年龄", `${s(patient.gender, "—")} / ${patient.age != null ? patient.age + "岁" : "—"}`),
    patient.diagnosis ? kv("初步诊断", patient.diagnosis) : null,
    patient.icdCode ? kv("ICD编码", patient.icdCode) : null,
    patient.tnmStage ? kv("TNM分期", patient.tnmStage) : null,
    patient.pathologyType ? kv("病理类型", patient.pathologyType) : null,
    patient.department ? kv("就诊科室", `${patient.department}${patient.doctor ? "（" + patient.doctor + "）" : ""}`) : null,
  ].filter(Boolean);

  const rightItems = [];
  if (patient.consultationPurpose) {
    rightItems.push({ text: "会诊目的：", options: { bold: true, fontSize: FS.cardBody } });
    rightItems.push({ text: patient.consultationPurpose, options: { fontSize: FS.cardBody } });
    rightItems.push({ text: "", options: { fontSize: FS.cardBody } });
  }
  if (patient.urgency || patient.urgencyLevel) {
    const urgencyText = patient.urgencyLevel || patient.urgency || "待补充";
    rightItems.push({ text: `急症状态：${urgencyText}`, options: { bold: true, fontSize: FS.cardBody, color: C.orange } });
    rightItems.push({ text: "", options: { fontSize: FS.cardBody } });
  }
  if (patient.treatmentStatus) {
    rightItems.push(kv("治疗情况", patient.treatmentStatus));
  }
  if (patient.consultationTime) {
    rightItems.push(kv("会诊时间", patient.consultationTime));
  }
  if (patient.comorbidities && patient.comorbidities.length > 0) {
    rightItems.push(kv("合并症", patient.comorbidities.join("、")));
  }

  if (leftItems.length === 0 && rightItems.length === 0) {
    leftItems.push({ text: "暂无患者小结数据", options: { fontSize: FS.cardBody, color: C.gray } });
  }

  addDualCardSlide(pres, "患者小结", "基本信息", leftItems, C.accent, "会诊目的与急症", rightItems.length > 0 ? rightItems : [{ text: "待补充", options: { fontSize: FS.cardBody, color: C.gray } }], C.orange);

  // 检查内容是否超限，需要拆分
  const totalChars = estimateChars(leftItems) + estimateChars(rightItems);
  if (totalChars > LIMITS.maxCharsPerPage && patient.conditionSummary) {
    // 添加诊断详情页
    const summaryLines = patient.conditionSummary.split(/[。；\n]/).filter(s => s.trim());
    const { head, rest } = splitItems(summaryLines, 10);
    if (head.length > 0) {
      addSingleCardSlide(pres, "病情摘要", "详细病情", head.map(t => t.trim() + "。"), C.accent);
    }
    if (rest.length > 0) {
      buildAppendixPages(pres, "病情摘要", rest.map(t => t.trim() + "。"), "detail", C.accent);
    }
    // 将全文写入第一页备注
    const lastSlide = pres.slides[pres.slides.length - 1];
    if (lastSlide) lastSlide.addNotes("【病情摘要全文】\n" + patient.conditionSummary);
  }
}

/** 关键数据（检查 + 检验） - 按内容量自动拆分多页 */
function buildKeyData(pres, patient) {
  // 检查结果卡片
  const examItems = [];
  if (patient.examinations && patient.examinations.length > 0) {
    patient.examinations.forEach(exam => {
      examItems.push({ text: `${exam.name}${exam.date ? "（" + exam.date + "）" : ""}`, options: { bold: true, fontSize: FS.cardBody } });
      (exam.findings || []).forEach(f => {
        examItems.push({ text: f, options: { fontSize: FS.cardBody } });
      });
      examItems.push({ text: "", options: { fontSize: FS.cardBody } });
    });
    if (examItems.length > 0 && examItems[examItems.length - 1].text === "") examItems.pop();
  }
  if (examItems.length === 0) {
    examItems.push({ text: "暂无检查数据", options: { fontSize: FS.cardBody, color: C.gray } });
  }

  // 检验 + 基因结果卡片
  const labItems = [];
  if (patient.labResults && patient.labResults.length > 0) {
    patient.labResults.forEach(cat => {
      labItems.push({ text: `${cat.category}${cat.date ? "（" + cat.date + "）" : ""}`, options: { bold: true, fontSize: FS.cardBody } });
      (cat.items || []).forEach(item => {
        const st = item.status;
        const color = st === "high" || st === "abnormal" ? C.orange : st === "low" ? C.orange : C.darkText;
        labItems.push({ text: `${item.name} ${item.value}`, options: { fontSize: FS.cardBody, color } });
      });
      labItems.push({ text: "", options: { fontSize: FS.cardBody } });
    });
    if (labItems.length > 0 && labItems[labItems.length - 1].text === "") labItems.pop();
  }
  if (patient.geneticTests && patient.geneticTests.length > 0) {
    labItems.push({ text: "基因检测", options: { bold: true, fontSize: FS.cardBody } });
    patient.geneticTests.forEach(g => {
      labItems.push({ text: `${g.name}：${g.result}`, options: { fontSize: FS.cardBody, color: C.green } });
    });
  }
  if (labItems.length === 0) {
    labItems.push({ text: "暂无检验数据", options: { fontSize: FS.cardBody, color: C.gray } });
  }

  // 内容量检查与拆分
  const examChars = estimateChars(examItems);
  const labChars = estimateChars(labItems);
  const keyDataLimits = LIMITS.keyData || {};
  const dualThreshold = keyDataLimits.dualCardThreshold || 250;
  const singleMaxChars = keyDataLimits.singleCardMaxChars || 350;
  const singleMaxLines = keyDataLimits.singleCardMaxLines || 12;

  // 辅助函数：将 items 拆分为多个批次
  function splitItemsToBatches(items, maxChars, maxLines) {
    const batches = [];
    let currentBatch = [];
    let currentChars = 0;
    let currentLines = 0;

    items.forEach(item => {
      const itemChars = typeof item.text === 'string' ? item.text.length : 0;
      const isLine = item.text !== ""; // 空行不计入行数

      // 检查是否需要开始新批次
      if (currentChars + itemChars > maxChars || currentLines >= maxLines) {
        if (currentBatch.length > 0) {
          // 移除末尾空行
          if (currentBatch[currentBatch.length - 1].text === "") currentBatch.pop();
          batches.push(currentBatch);
          currentBatch = [];
          currentChars = 0;
          currentLines = 0;
        }
      }

      currentBatch.push(item);
      currentChars += itemChars;
      if (isLine) currentLines++;
    });

    if (currentBatch.length > 0) {
      if (currentBatch[currentBatch.length - 1].text === "") currentBatch.pop();
      batches.push(currentBatch);
    }

    return batches;
  }

  // 决策：双卡片还是拆分多页
  if (examChars <= dualThreshold && labChars <= dualThreshold) {
    // 内容较少，使用双卡片布局
    addDualCardSlide(pres, "关键数据", "检查结果", examItems, C.accent, "检验与基因检测", labItems, C.orange);
  } else {
    // 内容较多，拆分为独立页（每页内容过多时进一步拆分）
    const examBatches = splitItemsToBatches(examItems, singleMaxChars, singleMaxLines);
    const labBatches = splitItemsToBatches(labItems, singleMaxChars, singleMaxLines);

    // 检查结果页
    if (examBatches.length === 1) {
      addSingleCardSlide(pres, "关键数据 · 检查结果", "检查结果", examBatches[0], C.accent);
    } else {
      examBatches.forEach((batch, i) => {
        const suffix = examBatches.length > 1 ? `(${i + 1}/${examBatches.length})` : "";
        addSingleCardSlide(pres, `关键数据 · 检查结果${suffix}`, "检查结果", batch, C.accent);
      });
    }

    // 检验结果页
    if (labBatches.length === 1) {
      addSingleCardSlide(pres, "关键数据 · 检验结果", "检验与基因检测", labBatches[0], C.orange);
    } else {
      labBatches.forEach((batch, i) => {
        const suffix = labBatches.length > 1 ? `(${i + 1}/${labBatches.length})` : "";
        addSingleCardSlide(pres, `关键数据 · 检验结果${suffix}`, "检验与基因检测", batch, C.orange);
      });
    }
  }

  // 检查结果详细报告 → 备注
  const detailNotes = [];
  if (patient.examinations) {
    patient.examinations.forEach(e => { if (e.detailText) detailNotes.push(`【${e.name}】\n${e.detailText}`); });
  }
  if (patient.geneticTests) {
    patient.geneticTests.forEach(g => { if (g.detailText) detailNotes.push(`【${g.name}基因检测】\n${g.detailText}`); });
  }
  if (detailNotes.length > 0) {
    // 写入最近一页的备注
    const lastSlide = pres.slides[pres.slides.length - 1];
    if (lastSlide) {
      lastSlide.addNotes(detailNotes.join("\n\n"));
    }
  }
}

/** 治疗情况 */
function buildTreatment(pres, patient) {
  const items = [];
  if (patient.currentRegimen) items.push(kv("当前方案", patient.currentRegimen, { bold: true }));
  if (patient.completedCycles) items.push(kv("已完成周期", patient.completedCycles));
  if (patient.efficacy) items.push(kv("疗效评估", patient.efficacy, patient.efficacy.includes("进展") ? { color: C.orange } : {}));
  if (patient.treatmentStatus) items.push(kv("总体状态", patient.treatmentStatus));

  if (patient.treatmentHistory && patient.treatmentHistory.length > 0) {
    items.push({ text: "", options: { fontSize: FS.cardBody } });
    items.push({ text: "治疗经过：", options: { bold: true, fontSize: FS.cardBody } });
    patient.treatmentHistory.forEach(th => {
      items.push({ text: `${th.phase || ""} ${th.regimen || ""} → ${th.response || "—"}`, options: { bullet: true, fontSize: FS.cardBody } });
    });
  }

  if (items.length === 0) {
    items.push({ text: "暂无治疗数据", options: { fontSize: FS.cardBody, color: C.gray } });
  }

  addSingleCardSlide(pres, "治疗情况", "治疗概况", items, C.green);

  // 详细治疗记录 → 备注
  if (patient.treatmentDetailText) {
    const lastSlide = pres.slides[pres.slides.length - 1];
    if (lastSlide) lastSlide.addNotes("【详细治疗记录】\n" + patient.treatmentDetailText);
  }
}

/** 重点摘要 / 待讨论问题 */
function buildDiscussion(pres, patient) {
  if (!patient.discussionPoints || patient.discussionPoints.length === 0) {
    // 默认三列模板
    addTripleCardSlide(pres, "重点摘要", [
      { title: "诊断要点", color: C.accent, items: [{ text: s(patient.diagnosis, "待补充"), options: { fontSize: FS.cardBody - 1 } }] },
      { title: "关键发现", color: C.orange, items: [{ text: "待补充", options: { fontSize: FS.cardBody - 1, color: C.gray } }] },
      { title: "待讨论事项", color: C.green, items: [{ text: "待补充", options: { fontSize: FS.cardBody - 1, color: C.gray } }] },
    ], true);
    return;
  }

  // 每类讨论点 6 条上限，超出拆页
  const allCards = patient.discussionPoints.map(dp => ({
    title: dp.category,
    color: C.accent, // 会在下面按索引分配颜色
    items: dp.items || [],
  }));

  const colorPalette = [C.accent, C.orange, C.green];
  allCards.forEach((c, i) => { c.color = colorPalette[i % colorPalette.length]; });

  // 取前三类作为主摘要页（深色背景）
  const mainCards = allCards.slice(0, 3);
  addTripleCardSlide(pres, "重点摘要", mainCards, true);

  // 剩余类别 → 续页
  let remaining = allCards.slice(3);
  while (remaining.length > 0) {
    const batch = remaining.slice(0, 3);
    // 续页可以放 1-3 个卡片，自适应
    if (batch.length === 3) {
      addTripleCardSlide(pres, "重点摘要（续）", batch, true);
    } else if (batch.length === 2) {
      // 两卡片用双卡布局
      addDualCardSlide(pres, "重点摘要（续）", batch[0].title, buildTextArray(batch[0].items, FS.cardBody - 1), batch[0].color, batch[1].title, buildTextArray(batch[1].items, FS.cardBody - 1), batch[1].color);
    } else {
      addSingleCardSlide(pres, "重点摘要（续）", batch[0].title, buildTextArray(batch[0].items, FS.cardBody - 1), batch[0].color);
    }
    remaining = remaining.slice(3);
  }

  // 检查是否有超长讨论点需要拆页到附录
  const allItems = patient.discussionPoints.flatMap(dp => dp.items || []);
  if (allItems.length > 12) {
    buildAppendixPages(pres, "讨论要点", allItems.slice(12), "discussion", C.accent);
  }
}

/** 附录页（卡片布局） */
function buildAppendixPages(pres, category, lines, subType, accentColor) {
  if (!lines || lines.length === 0) return;

  const maxLines = LIMITS.appendix.maxLines || 14;
  const totalPages = Math.ceil(lines.length / maxLines);

  for (let p = 0; p < totalPages; p++) {
    const pageLines = lines.slice(p * maxLines, (p + 1) * maxLines);
    const label = APPENDIX.pageLabel
      .replace("{类别名}", category)
      .replace("{pageNo}", p + 1)
      .replace("{totalPages}", totalPages);

    const slide = pres.addSlide();
    slide.background = { color: C.cardBg };
    slide.addText(label, { x: 0.6, y: 0.3, w: 8.8, h: 0.6, fontSize: FS.pageTitle - 2, fontFace: FONT, color: C.navy, bold: true });

    // 卡片容器
    const contentTop = L.appendix.contentTop;
    const contentBottom = L.appendix.contentBottom;
    const cardHeight = contentBottom - contentTop;

    slide.addShape(pres.shapes.RECTANGLE, { x: 0.6, y: contentTop, w: 8.8, h: cardHeight, fill: { color: C.white }, line: { color: "E0E0E0", width: 0.5 } });
    slide.addShape(pres.shapes.RECTANGLE, { x: 0.6, y: contentTop, w: 0.06, h: cardHeight, fill: { color: accentColor || C.accent } });

    const textItems = pageLines.map((line, i) => {
      if (typeof line === "string") return { text: line, options: { breakLine: i < pageLines.length - 1, fontSize: FS.appendixBody } };
      return { ...line, options: { ...line.options, breakLine: i < pageLines.length - 1 } };
    });

    slide.addText(textItems, { x: 0.9, y: contentTop + 0.15, w: 8.3, h: cardHeight - 0.3, fontFace: FONT, color: C.darkText, lineSpacingMultiple: 1.3 });
  }
}

/** 附录表格页（检验数据表格） */
function buildAppendixTable(pres, category, headers, rows, accentColor) {
  if (!rows || rows.length === 0) return;

  const maxRows = LIMITS.appendix.tableMaxRows || 11;
  const rowH = LIMITS.appendix.tableRowHeight || 0.35;
  const totalPages = Math.ceil(rows.length / maxRows);

  for (let p = 0; p < totalPages; p++) {
    const pageRows = rows.slice(p * maxRows, (p + 1) * maxRows);
    const label = APPENDIX.pageLabel
      .replace("{类别名}", category)
      .replace("{pageNo}", p + 1)
      .replace("{totalPages}", totalPages);

    const slide = pres.addSlide();
    slide.background = { color: C.cardBg };
    slide.addText(label, { x: 0.6, y: 0.3, w: 8.8, h: 0.6, fontSize: FS.pageTitle - 2, fontFace: FONT, color: C.navy, bold: true });

    // 表格
    const allRows = [headers.map(h => ({ text: h, options: { bold: true, fontSize: FS.appendixBody, color: C.white, fill: { color: accentColor || C.accent }, align: "center" } }))];
    pageRows.forEach(row => {
      allRows.push(row.map(cell => ({ text: String(s(cell, "—")), options: { fontSize: FS.appendixBody - 1, color: C.darkText } })));
    });

    const tableH = (allRows.length) * rowH;
    slide.addTable(allRows, { x: 0.6, y: 1.1, w: 8.8, h: tableH, fontFace: FONT, border: { type: "solid", color: "E0E0E0" }, colW: headers.map(() => 8.8 / headers.length), rowH: rowH });
  }
}

/** 资料补充提醒 */
function buildMissingDataReminder(pres, patient) {
  if (!patient.missingData || patient.missingData.length === 0) return;

  const emergencyItems = [];
  const recommendedItems = [];
  const optionalItems = [];

  patient.missingData.forEach((item, i) => {
    const text = `${i + 1}. ${typeof item === "string" ? item : item.item}${typeof item === "object" && item.reason ? " — " + item.reason : ""}`;
    const urgency = typeof item === "object" ? item.urgency : "recommended";
    if (urgency === "emergency") emergencyItems.push({ text, options: { fontSize: FS.cardBody, color: C.orange } });
    else if (urgency === "optional") optionalItems.push({ text, options: { fontSize: FS.cardBody } });
    else recommendedItems.push({ text, options: { fontSize: FS.cardBody } });
  });

  const allItems = [];
  if (emergencyItems.length > 0) {
    allItems.push({ text: "紧急缺失：", options: { bold: true, fontSize: FS.cardBody + 1, color: C.orange } });
    allItems.push(...emergencyItems);
    allItems.push({ text: "", options: { fontSize: FS.cardBody } });
  }
  if (recommendedItems.length > 0) {
    allItems.push({ text: "建议补充：", options: { bold: true, fontSize: FS.cardBody + 1 } });
    allItems.push(...recommendedItems);
    allItems.push({ text: "", options: { fontSize: FS.cardBody } });
  }
  if (optionalItems.length > 0) {
    allItems.push({ text: "可选补充：", options: { bold: true, fontSize: FS.cardBody + 1, color: C.gray } });
    allItems.push(...optionalItems);
  }

  if (allItems.length > 0) {
    addSingleCardSlide(pres, "资料补充提醒", "会诊前需补充资料", allItems, C.orange);
  }
}

// ============================================================
// 7. 主流程
// ============================================================

function generatePPTX() {
  const pres = new pptxgen();
  pres.layout = "LAYOUT_16x9";
  pres.author = config.output.author || "MDT System";
  pres.title = config.output.title || "MDT 病例讨论";

  // 封面（如果只有一个患者，用患者信息；多位患者时首页为总览）
  if (patients.length === 1) {
    buildCover(pres, patients[0], 0, 1);
  } else {
    // 多患者总览封面
    const covSlide = pres.addSlide();
    covSlide.background = { color: C.navy };
    covSlide.addShape(pres.shapes.RECTANGLE, { x: 0, y: 0, w: 10, h: 0.06, fill: { color: C.accent } });
    covSlide.addText("MDT 病例讨论", { x: 0.6, y: 1.2, w: 8.8, h: 1.0, fontSize: FS.coverTitle, fontFace: FONT, color: C.white, bold: true });
    covSlide.addText(`共 ${patients.length} 例病例`, { x: 0.6, y: 2.4, w: 8.8, h: 0.6, fontSize: FS.coverSub, fontFace: FONT, color: C.ice });
    const patientNames = patients.map(p => `${p.name}  ·  ${s(p.gender, "—")}  ·  ${p.age != null ? p.age + "岁" : "—"}  ·  ${s(p.diagnosis, "—")}`).join("\n");
    covSlide.addText(patientNames, { x: 0.6, y: 3.2, w: 8.8, h: 1.2, fontSize: FS.coverMeta, fontFace: FONT, color: C.ice, lineSpacingMultiple: 1.4 });
    covSlide.addText(generateDate, { x: 0.6, y: 4.2, w: 4, h: 0.4, fontSize: FS.coverDate, fontFace: FONT, color: C.gray });
  }

  // 每个患者的标准页面
  patients.forEach((patient, idx) => {
    const patientSlideStart = pres.slides.length; // 记录该患者起始 slide 索引
    if (patients.length > 1) {
      // 多患者时每人一个封面
      buildCover(pres, patient, idx, patients.length);
    }

    buildPatientSummary(pres, patient);
    buildKeyData(pres, patient);
    buildTreatment(pres, patient);
    buildDiscussion(pres, patient);
    buildMissingDataReminder(pres, patient);

    // 内容超限时生成附录
    buildContentAppendix(pres, patient, patientSlideStart);
  });

  // 写入文件
  return pres.writeFile({ fileName: fullOutputPath }).then(() => {
    console.log("PPT生成成功: " + fullOutputPath);
    console.log("===AGENTRT_OUTPUT_FILE:" + fullOutputPath + "===");
    return fullOutputPath;
  });
}

/** 内容超限时自动生成附录 */
function buildContentAppendix(pres, patient, slideStart) {
  const notesText = [];

  // 检验详细数据附录
  if (patient.labResults && patient.labResults.length > 0) {
    let totalLabRows = 0;
    patient.labResults.forEach(cat => { totalLabRows += (cat.items || []).length; });

    if (totalLabRows > 8) {
      // 按类别拆分为附录表格
      patient.labResults.forEach(cat => {
        const headers = ["项目", "结果", "参考范围"];
        const rows = (cat.items || []).map(item => [item.name, item.value, item.referenceRange || "—"]);
        buildAppendixTable(pres, `检验 · ${cat.category}`, headers, rows, C.accent);
      });
    }
  }

  // 长篇病情摘要写入备注
  if (patient.conditionSummary && patient.conditionSummary.length > 500) {
    notesText.push("【病情摘要全文】\n" + patient.conditionSummary);
  }

  // 长篇检查报告写入备注
  if (patient.examinations) {
    patient.examinations.forEach(e => {
      if (e.detailText && e.detailText.length > 200) {
        notesText.push(`【${e.name}完整报告】\n${e.detailText}`);
      }
    });
  }

  // 将备注写入该患者的封面 slide
  if (notesText.length > 0 && slideStart < pres.slides.length) {
    pres.slides[slideStart].addNotes(notesText.join("\n\n"));
  }
}

// ============================================================
// 8. 执行
// ============================================================

generatePPTX().catch(e => {
  console.error("PPT生成失败:", e.message || e);
  process.exit(1);
});