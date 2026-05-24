import { PART_MAPPING } from "../registry/PartRenderer"
import PluginPartDisplay from "./PluginPartDisplay.vue"
import ReasoningPartDisplay from "./ReasoningPartDisplay.vue"
import TextPartDisplay from "./TextPartDisplay.vue"
import ToolPartDisplay from "./ToolPartDisplay.vue"

PART_MAPPING["tool"] = ToolPartDisplay
PART_MAPPING["text"] = TextPartDisplay
PART_MAPPING["reasoning"] = ReasoningPartDisplay
PART_MAPPING["plugin"] = PluginPartDisplay
