// 灵犀设计稿色彩系统 — 与 agt_client_design/src/app/App.tsx 的 C 常量对应
export const C = {
  appBg: '#E8ECE5',
  shell: '#F9FAF7',
  sidebar: '#F3F5F0',
  mainBg: '#FCFCFA',
  panel: '#FFFFFF',
  panelAlt: '#F7F8F4',
  border: 'rgba(24, 33, 22, 0.08)',
  borderStrong: 'rgba(24, 33, 22, 0.14)',
  text: '#1F2A1F',
  textDim: '#445244',
  textMute: '#7A8576',
  textFaint: '#A1A99C',
  accent: '#1F8F63',
  accentSoft: '#E3F4EC',
  accentStrong: '#146C4A',
  olive: '#6D7A53',
  amber: '#B7791F',
  amberSoft: '#FFF2DB',
  red: '#C24141',
  redSoft: '#FEE7E7',
  blueSoft: '#EAF2FF',
  blue: '#355C9B',
  shadow: '0 20px 50px rgba(43, 54, 40, 0.10)',

  // 语义 token — 统一 hover/danger/onDark，避免裸 rgba(0,0,0,*) 与 #fff/#e53e3e 散落
  onDark: '#FCFCFA',                       // 深色背景上的前景文字（off-white，非纯白）
  hover: 'rgba(24, 33, 22, 0.06)',         // 通用悬浮态 — 绿色调，与 border 同族
  hoverStrong: 'rgba(24, 33, 22, 0.10)',   // 悬浮强态/active
  danger: '#C24141',                       // 危险色（= red，语义别名）
  dangerSoft: '#FEE7E7',                   // 危险浅底（= redSoft，语义别名）
} as const

// 状态徽章颜色映射
export function badgeStyle(status: string): { background: string; color: string } {
  if (
    status === 'in_progress' || status === 'running' || status === '活跃' ||
    status === '已连接' || status === '运行中' || status === 'active' ||
    status === '已启用' || status === '在线' || status === '已加载'
  ) {
    return { background: C.accentSoft, color: C.accentStrong }
  }
  if (
    status === 'waiting' || status === '待确认' || status === '试运行' ||
    status === 'paused' || status === '空闲' || status === '已暂停'
  ) {
    return { background: C.amberSoft, color: C.amber }
  }
  if (status === '待授权' || status === '上次失败需复核' || status === '失败' || status === '超时') {
    return { background: C.redSoft, color: C.red }
  }
  if (status === '已完成' || status === '未运行' || status === '未加载') {
    return { background: C.panelAlt, color: C.textMute }
  }
  if (status === '待执行') {
    return { background: C.blueSoft, color: C.blue }
  }
  if (status === '已中止') {
    return { background: C.amberSoft, color: C.amber }
  }
  return { background: C.panelAlt, color: C.textMute }
}
