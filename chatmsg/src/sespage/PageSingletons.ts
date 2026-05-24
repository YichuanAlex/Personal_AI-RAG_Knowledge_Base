import { SessionHandoffStore } from "../session/SessionHandoffStore"
import { DirectoryResolver } from "../session/DirectoryResolver"
import { OptimisticMessageHelper } from "../session/OptimisticMessageHelper"
import { CommandRegistry } from "../runtime/commands/CommandRegistry"
import { DragHandlers } from "../review/DragHandlers"
import { ScrollController } from "../session/ScrollController"
import { TurnBackfill } from "../sesturn/TurnBackfill"
import { KeyboardHandler } from "../session/KeyboardHandler"
import { ReviewDiffNavigator } from "../review/ReviewDiffNavigator"
import { TitleEditor } from "../session/TitleEditor"
import { ScrollGestureHandler } from "../session/ScrollGestureHandler"
import { DiffKindsComputer } from "../review/DiffKindsComputer"
import { SessionActions } from "../session/SessionCrud"
import { PromptSubmitHandler } from "../prompt/PromptSubmitHandler"

const handoff = new SessionHandoffStore()
const directoryResolver = new DirectoryResolver()
const optimisticMessageHelper = new OptimisticMessageHelper()
const commandRegistry = new CommandRegistry()
const dragHandlers = new DragHandlers()
const scrollCtrl = new ScrollController()
const turnBackfill = new TurnBackfill()
const keyboardHandler = new KeyboardHandler()
const reviewDiffNav = new ReviewDiffNavigator()
const titleEditor = new TitleEditor()
const scrollGesture = new ScrollGestureHandler()
const diffKindsComputer = new DiffKindsComputer()
const sessionActions = new SessionActions()
const promptSubmitHandler = new PromptSubmitHandler()

/** 会话页所有单例的集合类型 */
export interface SessionPageSingletons {
  handoff: SessionHandoffStore
  directoryResolver: DirectoryResolver
  optimisticMessageHelper: OptimisticMessageHelper
  commandRegistry: CommandRegistry
  dragHandlers: DragHandlers
  scrollCtrl: ScrollController
  turnBackfill: TurnBackfill
  keyboardHandler: KeyboardHandler
  reviewDiffNav: ReviewDiffNavigator
  titleEditor: TitleEditor
  scrollGesture: ScrollGestureHandler
  diffKindsComputer: DiffKindsComputer
  sessionActions: SessionActions
  promptSubmitHandler: PromptSubmitHandler
}

/**
 * 会话页单例注册中心
 *
 * 负责统一汇总会话页运行所需的跨模块单例对象。
 *
 * 核心功能：
 * - 集中暴露页面单例集合
 * - 作为 deps 注入的稳定入口
 */
export class PageSingletons {
  /**
   * 获取会话页单例集合
   *
   * @returns 会话页单例对象
   */
  static get(): SessionPageSingletons {
    // 统一由该入口返回单例，避免页面依赖分散直连具体实例
    return {
      handoff,
      directoryResolver,
      optimisticMessageHelper,
      commandRegistry,
      dragHandlers,
      scrollCtrl,
      turnBackfill,
      keyboardHandler,
      reviewDiffNav,
      titleEditor,
      scrollGesture,
      diffKindsComputer,
      sessionActions,
      promptSubmitHandler,
    }
  }
}
