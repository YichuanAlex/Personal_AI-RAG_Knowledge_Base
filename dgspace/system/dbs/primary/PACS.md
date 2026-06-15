# PACS

共 78 张表

---

## APPOINTMENT_ATTENTION_POINT（预约注意事项）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 预约注意事项标识 | APPOINTMENT_ATTENTION_POINT_ID | number | 19 | 0 | 是 | 否 |
| 检查项目字典标识 | EXAM_ITEM_DIC_ID | number | 19 | 0 | 否 | 是 |
| 预约注意事项描述 | ATTENTION_POINT_DESC | variableMultibyte | 4000 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建人员名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改人员名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## DIAG_DOC_GROUP（诊断医师分组）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 诊断医师分组 | DIAG_DOC_GROUP_ID | number | 19 | 0 | 是 | 否 |
| 诊断医师分组名称 | DIAG_DOC_GROUP_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 排序序号 | SEQ_NO | shortInteger |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建者标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建者名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改者标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改者名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## DIAG_DOC_GROUP_USER（诊断医师分组与人员关系）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 诊断医师分组与人员关系标识 | DIAG_DOC_GROUP_USER_ID | number | 19 | 0 | 是 | 否 |
| 用户标识 | USER_ID | number | 19 | 0 | 否 | 否 |
| 诊断医师分组 | DIAG_DOC_GROUP_ID | number | 19 | 0 | 否 | 否 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建人标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建人姓名 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改人姓名 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## DIAG_TEMPLATE_CONTENT（诊断模板内容）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 模板内容标识 | DIAG_TEMPLATE_CONTENT_ID | number | 19 | 0 | 是 | 否 |
| 模板树标识 | DIAG_TEMPLATE_TREE_ID | number | 19 | 0 | 否 | 否 |
| 模板项编码 | TEMPLATE_ITEM_NO | variableMultibyte | 20 | 0 | 否 | 是 |
| 模板内容 | TEMPLATE_CONTENT | vmbtmax | 0 | 0 | 否 | 是 |
| 是否加密 | ENCIPHER_FLAG | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## DIAG_TEMPLATE_TREE（诊断模板树）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 模板树标识 | DIAG_TEMPLATE_TREE_ID | number | 19 | 0 | 是 | 否 |
| 检查类别标识 | EXAM_CATEGORY_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 模板节点编码 | TEMPLATE_NODE_NO | variableMultibyte | 64 | 0 | 否 | 是 |
| 模板节点名称 | TEMPLATE_NODE_NAME | variableMultibyte | 64 | 0 | 否 | 是 |
| 模板节点字典编码 | DICT_TEMPLATE_NODE_NO | variableMultibyte | 64 |  | 否 | 是 |
| 父节点标识 | PARENT_TEMPLATE_TREE_ID | number | 19 | 0 | 否 | 是 |
| 输入码一 | MEM1_NO | variableMultibyte | 30 | 0 | 否 | 是 |
| 输入码二 | MEM2_NO | variableMultibyte | 30 | 0 | 否 | 是 |
| 节点属性 | NODE_PROPERTY | variableMultibyte | 40 | 0 | 否 | 是 |
| 节点类型状态 | NODE_TYPE_STATUS | number | 19 | 0 | 否 | 是 |
| 私有用户编码 | PRIVATE_BY | number | 19 | 0 | 否 | 是 |
| 私有用户名称 | PRIVATE_USER_NAME | variableMultibyte | 32 | 0 | 否 | 是 |
| 是否叶子节点 | LEAF_NODE_FLAG | number | 19 | 0 | 否 | 是 |
| 是否默认 | DEFAULT_FLAG | number | 19 | 0 | 否 | 是 |
| 排序序号 | SEQ_NO | shortInteger |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## DOC_JOB_SCHEDULE（医生工作排班）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 医师工作排班标识 | DOC_JOB_SCHEDULE_ID | number | 19 | 0 | 是 | 否 |
| 医师排班字典标识 | DOC_SCHEDULE_DIC_ID | number | 19 | 0 | 否 | 否 |
| 用户标识 | USER_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 参加工作日期 | WORK_DATE | date |  |  | 否 | 是 |
| 锁定标志 | LOCK_FLAG | number | 19 | 0 | 否 | 是 |
| 暂停标志 | SUSPEND_FLAG | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建者标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建者名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改者标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改者名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## DOC_SCHEDULE_DIC（医师排班字典）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 医师排班字典标识 | DOC_SCHEDULE_DIC_ID | number | 19 | 0 | 是 | 否 |
| 诊断医师分组 | DIAG_DOC_GROUP_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 医师排班字典名称 | DOC_SCHEDULE_DIC_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 任务开始相对天数 | TASK_START_RELATIVE_DAYS | integer |  |  | 否 | 是 |
| 任务开始时间 | TASK_START_TIME | variableMultibyte | 10 |  | 否 | 是 |
| 任务结束相对天数 | TASK_END_RELATIVE_DAYS | integer |  |  | 否 | 是 |
| 任务结束时间 | TASK_END_TIME | variableMultibyte | 10 |  | 否 | 是 |
| 检查任务状态 | EXAM_TASK_STATUS | number | 19 | 0 | 否 | 是 |
| 分配基线分类代码 | ASSIGN_BASE_TYPE_CODE | number | 19 | 0 | 否 | 是 |
| 分配基线数 | ASSIGN_BASE_NUMBER | integer |  |  | 否 | 是 |
| 分配最大待处理 | ASSIGN_MAX_WAITING_NUMBER | integer |  |  | 否 | 是 |
| 医师排班字典属性 | DOC_SCHEDULE_DIC_PTY | variableCharacters | 8000 |  | 否 | 是 |
| 医师排班字典组号 | DOC_SCHEDULE_DIC_GROUP_NO | variableMultibyte | 64 |  | 否 | 是 |
| 启用标志 | ENABLED_FLAG | number | 19 | 0 | 否 | 是 |
| 排序序号 | SEQ_NO | shortInteger |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建者标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建者名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改者标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改者名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_APPOINTMENT_ITEM（检查预约项目）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查预约项目标识 | EXAM_APPOINTMENT_ITEM_ID | variableMultibyte | 256 |  | 是 | 否 |
| 检查预约排班标识 | EXAM_APPOINTMENT_SCHEDULE_ID | number | 19 | 0 | 否 | 否 |
| 检查项目字典标识 | EXAM_ITEM_DIC_ID | number | 19 | 0 | 否 | 是 |
| 急查允许预约标志 | URGENT_APPOINTMENT_FLAG | number | 19 | 0 | 否 | 是 |
| 急诊允许预约标志 | EMERGENCY_APPOINTMENT_FLAG | number | 19 | 0 | 否 | 是 |
| 项目占位数 | ITEM_OCCUPANCY_NUMBER | integer |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_APPOINTMENT_SCHEDULE（检查预约排班）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查预约排班标识 | EXAM_APPOINTMENT_SCHEDULE_ID | number | 19 | 0 | 是 | 否 |
| 检查分诊队列标识 | EXAM_TRIAGE_QUEUE_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 预约描述 | APPOINTMENT_DESC | variableMultibyte | 256 |  | 否 | 是 |
| 预约地点 | APPOINTMENT_ADDRESS | variableMultibyte | 256 |  | 否 | 是 |
| 预约类型代码 | APPOINTMENT_TYPE_CODE | number | 19 | 0 | 否 | 是 |
| 预约开始日期 | APPOINTMENT_START_DATE | date |  |  | 否 | 是 |
| 预约结束日期 | APPOINTMENT_END_DATE | date |  |  | 否 | 是 |
| 最大可预约天数 | APPOINTMENT_MAX_DAYS | integer |  |  | 否 | 是 |
| 预约当日开始时间 | APPOINTMENT_DAY_START_TIME | variableMultibyte | 10 |  | 否 | 是 |
| 预约当日结束时间 | APPOINTMENT_DAY_END_TIME | variableMultibyte | 10 |  | 否 | 是 |
| 预约时间间隔 | APPOINTMENT_TIME_INTERVAL | integer |  |  | 否 | 是 |
| 预约间隔可预约人数 | APPOINTMENT_MAX_PERSONS | integer |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_CATEGORY（检查类别）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查类别标识 | EXAM_CATEGORY_ID | number | 19 | 0 | 是 | 否 |
| 检查类别编码 | EXAM_CATEGORY_NO | variableMultibyte | 32 |  | 否 | 是 |
| 检查类别名称 | EXAM_CATEGORY_NAME | variableMultibyte | 256 |  | 否 | 是 |
| 执行科室标识 | EXEC_DEPT_ID | number | 19 | 0 | 否 | 是 |
| 执行科室编码 | EXEC_DEPT_NO | variableMultibyte | 32 |  | 否 | 是 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 否 |
| 是否可见 | VISIBLE_FLAG | number | 19 | 0 | 否 | 是 |
| 排序 | SEQ_NO | integer | 0 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_CATEGORY_EQUIPMENT（检查类别与设备关系）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查类别与设备关系标识 | EXAM_CATEGORY_EQUIPMENT_ID | number | 19 | 0 | 是 | 否 |
| 检查类别标识 | EXAM_CATEGORY_ID | number | 19 | 0 | 否 | 否 |
| 设备标识 | EXAM_EQUIPMENT_ID | number | 19 | 0 | 否 | 否 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_CATEGORY_FEE（检查类别归类费用）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查类别归类费用标识 | EXAM_CATEGORY_FEE_ID | number | 19 | 0 | 是 | 否 |
| 检查类别标识 | EXAM_CATEGORY_ID | number | 19 | 0 | 否 | 否 |
| 检查项目编码 | EXAM_ITEM_NO | variableMultibyte | 50 | 0 | 否 | 是 |
| 检查项目名称 | EXAM_ITEM_NAME | variableMultibyte | 50 | 0 | 否 | 是 |
| 项目分类外部映射编码 | EXTERN_ITEM_TYPE_NO | variableMultibyte | 50 | 0 | 否 | 是 |
| 含有胶片费用 | IS_CLUDING_FILM_FEE | number | 19 | 0 | 否 | 是 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 否 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_CATEGORY_PRINTFILE（检查类别与打印文件关系）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查类别与打印文件关系标识 | EXAM_CATEGORY_PRINTFILE_ID | number | 19 | 0 | 是 | 否 |
| 检查类别标识 | EXAM_CATEGORY_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 打印文件编码 | PRINT_FILE_NO | variableMultibyte | 64 |  | 否 | 是 |
| 打印文件名称 | PRINT_FILE_NAME | variableMultibyte | 100 | 0 | 否 | 是 |
| 是否默认 | DEFAULT_FLAG | number | 19 | 0 | 否 | 是 |
| 是否可见 | VISIBLE_FLAG | number | 19 | 0 | 否 | 是 |
| 排序 | SEQ_NO | integer | 0 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_CATEGORY_TECHNO_RULE（检查类别与医技号规则关系）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查类别与医技号规则关系标识 | EXAM_CATEGORY_TECHNO_RULE_ID | number | 19 | 0 | 是 | 否 |
| 影像号规则标识 | TECHNO_RULE_ID | number | 19 | 0 | 否 | 否 |
| 检查类别标识 | EXAM_CATEGORY_ID | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_DICTIONARY（检查字典）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查字典标识 | EXAM_DICTIONARY_ID | number | 19 | 0 | 是 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 否 |
| 字典分类名称 | DICT_CLASS_NAME | variableMultibyte | 40 | 0 | 否 | 是 |
| 字典项编码 | DICT_ITEM_NO | variableMultibyte | 40 | 0 | 否 | 是 |
| 字典项名称 | DICT_ITEM_NAME | variableMultibyte | 64 | 0 | 否 | 是 |
| 外部映射编码 | DICT_EXTERN_NO | variableMultibyte | 50 | 0 | 否 | 是 |
| 记忆码一 | MEM1_NO | variableMultibyte | 30 | 0 | 否 | 是 |
| 记忆码一 | MEM2_NO | variableMultibyte | 30 | 0 | 否 | 是 |
| 可修改标志 | ALTER_FLAG | number | 19 | 0 | 否 | 是 |
| 可见标志 | VISIBLE_FLAG | number | 19 | 0 | 否 | 是 |
| 排序 | SEQ_NO | integer | 0 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_ELEMENT_ITEM（检查元素项）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查元素项标识 | EXAM_ELEMENT_ITEM_ID | number | 19 | 0 | 是 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 元素项组名 | ELEMENT_ITEM_GROUP_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 绑定模型属性键 | BIND_MODEL_KEY | variableMultibyte | 64 |  | 否 | 是 |
| 绑定模型属性值 | BIND_MODEL_VALUE | variableMultibyte | 64 |  | 否 | 是 |
| 绑定模型属性名称 | BIND_MODEL_NAME | variableMultibyte | 256 |  | 否 | 是 |
| 元素项输入类型编码 | ELEMENT_ITEM_TYPE_NO | variableMultibyte | 64 |  | 否 | 是 |
| 元素项默认值 | ELEMENT_ITEM_DEFAULT_VALUE | variableMultibyte | 64 |  | 否 | 是 |
| 元素项数据属性 | ELEMENT_ITEM_DATA_PROPERTY | variableMultibyte | 32 |  | 否 | 是 |
| 模型来源 | MODEL_SOURCE | variableMultibyte | 64 |  | 否 | 是 |
| 数据来源类型编码 | DATA_SOURCE_TYPE_NO | variableMultibyte | 64 |  | 否 | 是 |
| 数据来源函数 | DATA_SOURCE_FUNCTION | variableCharacters | 8000 |  | 否 | 是 |
| 元素项名称 | ELEMENT_ITEM_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 元素项输入提示 | ELEMENT_ITEM_PLACEHOLDER | variableMultibyte | 128 |  | 否 | 是 |
| 元素项关系集 | ELEMENT_ITEM_RELATION_SET | variableMultibyte | 256 |  | 否 | 是 |
| 元素项关系默认值 | ELEMENT_ITEM_RELATION_DEFAULT | variableMultibyte | 32 |  | 否 | 是 |
| 元素项正则校验文本 | ELEMENT_ITEM_REGEX_TEXT | variableMultibyte | 1024 |  | 否 | 是 |
| 触发事件类型编码 | TRIGGER_EVENT_TYPE_NO | variableMultibyte | 64 |  | 否 | 是 |
| 触发事件函数 | TRIGGER_EVENT_FUNCTION | variableCharacters | 4000 |  | 否 | 是 |
| 元素项CSS样式 | ELEMENT_ITEM_CSS | variableCharacters | 8000 |  | 否 | 是 |
| 元素项使用范围 | ELEMENT_ITEM_BOUNDARY | variableMultibyte | 128 |  | 否 | 是 |
| 是否为筛选项 | IS_FILTER | number | 19 | 0 | 否 | 是 |
| 是否字典 | IS_DICTIONARY | number | 19 | 0 | 否 | 是 |
| 是否接口 | IS_INTERFACE | number | 19 | 0 | 否 | 是 |
| 是否只读 | IS_READ_ONLY | number | 19 | 0 | 否 | 是 |
| 必填标志 | REQUIRED_FLAG | number | 19 | 0 | 否 | 是 |
| 排序序号 | SEQ_NO | shortInteger |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_EQUIPMENT（检查设备）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 设备标识 | EXAM_EQUIPMENT_ID | number | 19 | 0 | 是 | 否 |
| 设备名称 | EQUIPMENT_NAME | variableMultibyte | 50 | 0 | 否 | 是 |
| 设备位置 | EQUIPMENT_ADDRESS | variableMultibyte | 200 | 0 | 否 | 是 |
| 设备模式 | MODALITY_NO | variableMultibyte | 64 |  | 否 | 是 |
| 设备主机名 | EQUIPMENT_HOSTNAME | variableMultibyte | 256 |  | 否 | 是 |
| 设备IP | EQUIPMENT_IP | variableMultibyte | 20 | 0 | 否 | 是 |
| 设备端口 | EQUIPMENT_PORT | variableMultibyte | 10 | 0 | 否 | 是 |
| 设备候诊人数 | EQUIPMENT_WAITING_COUNT | integer |  |  | 否 | 是 |
| 许可证编码 | LICENSE_NO | variableMultibyte | 255 | 0 | 否 | 是 |
| 移动设备类型 | MOBILE_EQUIPMENT_TYPE | variableMultibyte | 64 |  | 否 | 是 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 否 |
| 是否可见 | VISIBLE_FLAG | number | 19 | 0 | 否 | 是 |
| 排序 | SEQ_NO | integer | 0 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_EQUIPMENT_TABOO_ITEMS（检查设备禁忌项目）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查设备禁忌项目标识 | EXAM_EQUIPMENT_TABOO_ITEMS_ID | number | 19 | 0 | 是 | 否 |
| 检查项目字典标识 | EXAM_ITEM_DIC_ID | number | 19 | 0 | 否 | 否 |
| 设备标识 | EXAM_EQUIPMENT_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_ITEM_DIC（检查项目字典）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查项目字典标识 | EXAM_ITEM_DIC_ID | number | 19 | 0 | 是 | 否 |
| 检查类别标识 | EXAM_CATEGORY_ID | number | 19 | 0 | 否 | 是 |
| 检查项目编码 | EXAM_ITEM_NO | variableMultibyte | 50 | 0 | 否 | 是 |
| 检查项目名称 | EXAM_ITEM_NAME | variableMultibyte | 50 | 0 | 否 | 是 |
| 检查项目组 | EXAM_ITEM_GROUP | variableMultibyte | 64 | 0 | 否 | 是 |
| 本地项目标志 | LOCAL_ITEM_FLAG | number | 19 | 0 | 否 | 是 |
| 诊断模板树标识 | DIAG_TEMPLATE_TREE_ID | number | 19 | 0 | 否 | 是 |
| 所属部位编码 | POSITION_NO | variableMultibyte | 64 | 0 | 否 | 是 |
| 曝光次数 | RADIATION_TIMES | integer | 0 | 0 | 否 | 是 |
| 外部映射编码 | EXTERN_NO | variableMultibyte | 50 | 0 | 否 | 是 |
| 项目分类外部映射编码 | EXTERN_ITEM_TYPE_NO | variableMultibyte | 50 | 0 | 否 | 是 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 否 |
| 是否可见 | VISIBLE_FLAG | number | 19 | 0 | 否 | 是 |
| 项目组排序 | ITEM_GROUP_SEQ_NO | integer |  |  | 否 | 是 |
| 排序 | SEQ_NO | integer | 0 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_ITEM_PROTOCOL（检查项目协议）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 项目协议标识 | EXAM_ITEM_PROTOCOL_ID | number | 19 | 0 | 是 | 否 |
| WORKLIST规则标识 | WORKLIST_RULE_ID | number | 19 | 0 | 否 | 否 |
| 检查项目字典标识 | EXAM_ITEM_DIC_ID | number | 19 | 0 | 否 | 否 |
| 协议编码 | PROTOCOL_NO | variableMultibyte | 50 | 0 | 否 | 是 |
| 协议涵义 | PROTOCOL_MEANING | variableMultibyte | 50 | 0 | 否 | 是 |
| 协议代号 | PROTOCOL_DESIGNATOR | variableMultibyte | 50 | 0 | 否 | 是 |
| 设备版本 | EQUIPMENT_VERSION | variableMultibyte | 50 | 0 | 否 | 是 |
| 字符集代码 | CHARACTERSET_CODE | number | 19 | 0 | 否 | 是 |
| 是否可见 | VISIBLE_FLAG | number | 19 | 0 | 否 | 是 |
| 排序 | SEQ_NO | integer | 0 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_ITEM_WORKLOAD_WEIGHT（检查项目工作量权重）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查项目工作量权重标识 | EXAM_ITEM_WORKLOAD_WEIGHT_ID | number | 19 | 0 | 是 | 否 |
| 检查项目字典标识 | EXAM_ITEM_DIC_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 检查任务状态 | EXAM_TASK_STATUS | number | 19 | 0 | 否 | 是 |
| 检查项目权重 | EXAM_ITEM_WEIGHT | number | 19 | 2 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_LOGIC_RULE（检查逻辑规则）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查逻辑规则标识 | EXAM_LOGIC_RULE_ID | number | 19 | 0 | 是 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 检查逻辑规则编码 | EXAM_LOGIC_RULE_NO | variableMultibyte | 64 |  | 否 | 是 |
| 检查逻辑规则名称 | EXAM_LOGIC_RULE_NAME | variableMultibyte | 256 |  | 否 | 是 |
| 检查逻辑规则条件 | EXAM_LOGIC_RULE_CONDITION | variableCharacters | 8000 |  | 否 | 是 |
| 是否启用 | ENABLED_FLAG | number | 19 | 0 | 否 | 是 |
| 排序序号 | SEQ_NO | shortInteger |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建者标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建者名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改人名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_METHOD（检查方法）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查方法标识 | EXAM_METHOD_ID | number | 19 | 0 | 是 | 否 |
| 检查类别标识 | EXAM_CATEGORY_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 方法描述 | METHOD_DESC | variableMultibyte | 1024 | 0 | 否 | 是 |
| 是否可见 | VISIBLE_FLAG | number | 19 | 0 | 否 | 是 |
| 排序 | SEQ_NO | integer | 0 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_TRIAGE_QUEUE（检查分诊队列）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查分诊队列标识 | EXAM_TRIAGE_QUEUE_ID | number | 19 | 0 | 是 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 分诊队列名称 | TRIAGE_QUEUE_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 分诊对列前缀 | TRIAGE_QUEUE_PREFIX | variableMultibyte | 16 |  | 否 | 是 |
| 分诊队列属性 | TRIAGE_QUEUE_PTY | variableCharacters | 4000 |  | 否 | 是 |
| 是否可见标志 | VISIBLE_FLAG | number | 19 | 0 | 否 | 是 |
| 排序序号 | SEQ_NO | shortInteger |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## FILMING_CONSENSUS（专家共识）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 专家共识标识 | FILMING_CONSENSUS_ID | number | 19 | 0 | 是 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 摄影要点 | FILMING_POINT | vmbtmax | 0 | 0 | 否 | 是 |
| 标准影像描述 | STANDARD_IMAGE_DESC | vmbtmax | 0 | 0 | 否 | 是 |
| 检查项目编码 | EXAM_ITEM_NO | variableMultibyte | 50 | 0 | 否 | 是 |
| 是否可见 | VISIBLE_FLAG | number | 19 | 0 | 否 | 是 |
| 排序 | SEQ_NO | integer | 0 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## SCHEDULE_DAY_OF_WEEK（排班星期范围）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 排班星期范围标识 | SCHEDULE_DAY_OF_WEEK_ID | number | 19 | 0 | 是 | 否 |
| 检查预约排班标识 | EXAM_APPOINTMENT_SCHEDULE_ID | number | 19 | 0 | 否 | 否 |
| 星期代码 | DAY_OF_WEEK_CODE | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## TECHNO_RULE（医技号规则）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 影像号规则标识 | TECHNO_RULE_ID | number | 19 | 0 | 是 | 否 |
| 影像号规则名称 | TECHNO_RULE_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 当前号码 | CURRENT_NUMBER | integer | 0 | 0 | 否 | 是 |
| 前缀 | PRE_PART | variableMultibyte | 10 | 0 | 否 | 是 |
| 创建模式代码 | CREATE_MODE_CODE | number | 19 | 0 | 否 | 是 |
| 创建周期代码 | CREATE_CYCLE_CODE | number | 19 | 0 | 否 | 是 |
| 总长度 | TOTLE_LENGTH | integer | 0 | 0 | 否 | 是 |
| 是否回收 | RECYCLE_FLAG | number | 19 | 0 | 否 | 是 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 否 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## USER_TABOO_ITEMS（用户禁忌项目）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 用户禁忌项目标识 | USER_TABOO_ITEMS_ID | number | 19 | 0 | 是 | 否 |
| 检查项目字典标识 | EXAM_ITEM_DIC_ID | number | 19 | 0 | 否 | 否 |
| 用户标识 | USER_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## WORKLIST_ENCOUNTER_TYPE（规则与就诊类型）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 规则关联就诊类型标识 | WORKLIST_ENCOUNTER_TYPE_ID | number | 19 | 0 | 是 | 否 |
| WORKLIST规则标识 | WORKLIST_RULE_ID | number | 19 | 0 | 否 | 否 |
| 就诊类型编码 | ENCOUNTER_TYPE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## WORKLIST_EQUIPMENT（规则关联的设备）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 规则关联的设备标识 | WORKLIST_EQUIPMENT_ID | number | 19 | 0 | 是 | 否 |
| WORKLIST规则标识 | WORKLIST_RULE_ID | number | 19 | 0 | 否 | 否 |
| 设备标识 | EXAM_EQUIPMENT_ID | number | 19 | 0 | 否 | 否 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## WORKLIST_EXAM_CATEGORY（规则关联的检查类别）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 规则关联的检查类别标识 | WORKLIST_EXAM_CATEGORY_ID | number | 19 | 0 | 是 | 否 |
| 检查类别标识 | EXAM_CATEGORY_ID | number | 19 | 0 | 否 | 否 |
| WORKLIST规则标识 | WORKLIST_RULE_ID | number | 19 | 0 | 否 | 否 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## WORKLIST_RULE（WORKLIST规则）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| WORKLIST规则标识 | WORKLIST_RULE_ID | number | 19 | 0 | 是 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 设备AETITLE | EQP_AE_TITLE | variableMultibyte | 20 | 0 | 否 | 是 |
| 规则条件 | RULE_CONDITION | vmbtmax | 0 | 0 | 否 | 是 |
| 字符集代码 | CHARACTERSET_CODE | number | 19 | 0 | 否 | 是 |
| 发送项目方式代码 | SEND_ITEM_MODE_CODE | number | 19 | 0 | 否 | 是 |
| 检查任务状态 | EXAM_TASK_STATUS | number | 19 | 0 | 否 | 是 |
| 是否存在影像 | HAVING_IMAGE_FLAG | number | 19 | 0 | 否 | 是 |
| 是否拆分姓名 | SPLIT_NAME_FLAG | number | 19 | 0 | 否 | 是 |
| 是否同时发送姓名和拼音 | SEND_NAME_PINYIN_FLAG | number | 19 | 0 | 否 | 是 |
| 是否发送INSTANCEUID | SEND_INSTANCE_UID_FLAG | number | 19 | 0 | 否 | 是 |
| 是否可见 | VISIBLE_FLAG | number | 19 | 0 | 否 | 是 |
| 排序 | SEQ_NO | integer | 0 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## APPOINTMENT_DAY_SCHEDULE（预约日排班）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 预约日排班标识 | APPOINTMENT_DAY_SCHEDULE_ID | number | 19 | 0 | 是 | 否 |
| 检查预约排班标识 | EXAM_APPOINTMENT_SCHEDULE_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 预约日期 | APPOINTMENT_DATE | date |  |  | 否 | 是 |
| 预约开始时间 | APPOINTMENT_START_TIME | variableMultibyte | 10 |  | 否 | 是 |
| 预约结束时间 | APPOINTMENT_END_TIME | variableMultibyte | 10 |  | 否 | 是 |
| 可预约人数 | APPOINTMENT_TOTAL_COUNT | integer |  |  | 否 | 是 |
| 已预约人数 | APPOINTMENT_REAL_COUNT | integer |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## CONTRAST_MEDIUM_ALLERGY（造影剂过敏）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 造影剂过敏标识 | CONTRAST_MEDIUM_ALLERGY_ID | number | 19 | 0 | 是 | 否 |
| 业务角色标识 | BIZ_ROLE_ID | number | 19 | 0 | 否 | 否 |
| 造影剂编码 | CONTRAST_MEDIUM_NO | variableMultibyte | 32 |  | 否 | 是 |
| 造影剂名称 | CONTRAST_MEDIUM_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 过敏程度代码 | ALLERGY_LEVEL_CODE | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建人员名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改人员名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_APPOINTMENT（检查预约）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查预约标识 | EXAM_APPOINTMENT_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 预约日排班标识 | APPOINTMENT_DAY_SCHEDULE_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 检查分诊队列标识 | EXAM_TRIAGE_QUEUE_ID | number | 19 | 0 | 否 | 是 |
| 预约日期 | APPOINTMENT_DATE | date |  |  | 否 | 是 |
| 预约开始时间 | APPOINTMENT_START_TIME | variableMultibyte | 10 |  | 否 | 是 |
| 预约结束时间 | APPOINTMENT_END_TIME | variableMultibyte | 10 |  | 否 | 是 |
| 预约描述 | APPOINTMENT_DESC | variableMultibyte | 256 |  | 否 | 是 |
| 预约地点 | APPOINTMENT_ADDRESS | variableMultibyte | 256 |  | 否 | 是 |
| 预约号 | APPOINTMENT_NO | variableMultibyte | 8 |  | 否 | 是 |
| 预约打印标志 | APPOINTMENT_PRINT_FLAG | number | 19 | 0 | 否 | 是 |
| 申请单标识编码 | EXAM_REQUISITION_NO | variableMultibyte | 64 |  | 否 | 是 |
| 预约操作者标识 | APPOINTMENT_BY | number | 19 | 0 | 否 | 是 |
| 预约操作者名称 | APPOINTMENT_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_ATTACHMENT（检查附件）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查附件标识 | EXAM_ATTACHMENT_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 附件大小 | FILE_SIZE | shortInteger |  |  | 否 | 是 |
| 附件类别编码 | FILE_TYPE_NO | variableMultibyte | 20 | 0 | 否 | 是 |
| 上传的计算机MAC地址 | PC_MAC_ADDRESS | variableMultibyte | 128 | 0 | 否 | 是 |
| 上传计算机名称 | UPLOAD_PC_NAME | variableMultibyte | 50 | 0 | 否 | 是 |
| 上传文件UID | FILE_PACS_IMAGE_UID | variableMultibyte | 128 | 0 | 否 | 是 |
| 文件物理路径 | FILE_PATH | variableMultibyte | 128 | 0 | 否 | 是 |
| 文件创建时间 | FILE_CREATED_AT | dateTime | 0 | 0 | 否 | 是 |
| 是否上传PACS | UPLOAD_PACS_FLAG | number | 19 | 0 | 否 | 是 |
| 上传到PACS异常信息 | UPLOAD_PACS_ERROR_MSG | vmbtmax | 0 | 0 | 否 | 是 |
| 备注 | MEMO | variableMultibyte | 200 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_CHARGE_ITEM（检查收费项目）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查收费项标识 | EXAM_CHARGE_ITEM_ID | number | 19 | 0 | 是 | 否 |
| 检查申请标识 | EXAM_REQUISITION_ID | number | 19 | 0 | 否 | 是 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 检查申请编码 | EXAM_REQUISITION_NO | variableMultibyte | 64 |  | 否 | 是 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 检查医嘱项流水号 | EXAM_ORDER_ITEM_NO | variableMultibyte | 64 | 0 | 否 | 是 |
| 检查项目编码 | EXAM_ITEM_NO | variableMultibyte | 64 | 0 | 否 | 是 |
| 检查项目名称 | EXAM_ITEM_NAME | variableMultibyte | 128 | 0 | 否 | 是 |
| 检查项目组编号 | EXAM_ITEM_GROUP_NO | variableMultibyte | 64 | 0 | 否 | 是 |
| 项目分类外部映射编码 | EXTERN_ITEM_TYPE_NO | variableMultibyte | 50 |  | 否 | 是 |
| 检查项目价格 | EXAM_ITEM_PRICE | number | 19 | 2 | 否 | 是 |
| 检查项目数量 | EXAM_ITEM_QTY | number | 19 | 0 | 否 | 是 |
| 检查项目单位 | EXAM_ITEM_UNIT | variableMultibyte | 64 | 0 | 否 | 是 |
| 项目来源 | ITEM_SOURCE_CODE | number | 19 | 0 | 否 | 是 |
| 确收编码 | CONFIRMED_NO | variableMultibyte | 32 |  | 否 | 是 |
| 项目收费状态 | ITEM_CHARGE_STATUS | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_CRITICAL_VALUES（检查危急值）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查危急值标识 | EXAM_CRITICAL_VALUES_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 打电话人员标识 | CALLER_ID | number | 19 | 0 | 否 | 是 |
| 打电话人员名称 | CALLER_NAME | variableMultibyte | 32 |  | 否 | 是 |
| 打电话时间 | CALLED_AT | dateTime |  |  | 否 | 是 |
| 患者电话 | PATIENT_TEL | variableMultibyte | 32 |  | 否 | 是 |
| 被通知病区标识 | INFORMED_WARD_ID | number | 19 | 0 | 否 | 是 |
| 被通知病区编码 | INFORMED_WARD_NO | variableMultibyte | 16 |  | 否 | 是 |
| 被通知病区名称 | INFORMED_WARD_NAME | variableMultibyte | 32 |  | 否 | 是 |
| 被通知病区电话 | INFORMED_WARD_TEL | variableMultibyte | 32 |  | 否 | 是 |
| 被通知科室标识 | INFORMED_DEPT_ID | number | 19 | 0 | 否 | 是 |
| 被通知科室编码 | INFORMED_DEPT_NO | variableMultibyte | 16 |  | 否 | 是 |
| 被通知科室名称 | INFORMED_DEPT_NAME | variableMultibyte | 32 |  | 否 | 是 |
| 被通知科室电话 | INFORMED_DEPT_TEL | variableMultibyte | 32 |  | 否 | 是 |
| 被通知医生标识 | INFORMED_DOC_ID | number | 19 | 0 | 否 | 是 |
| 被通知医生编码 | INFORMED_DOC_NO | variableMultibyte | 16 |  | 否 | 是 |
| 被通知医生名称 | INFORMED_DOC_NAME | variableMultibyte | 32 |  | 否 | 是 |
| 被通知医生电话 | INFORMED_DOC_TEL | variableMultibyte | 32 |  | 否 | 是 |
| 危急值描述 | CRITICAL_VALUES_DESC | variableMultibyte | 256 |  | 否 | 是 |
| 危急值状态 | CRITICAL_VALUES_STATUS | number | 19 | 0 | 否 | 是 |
| 确认人标识 | COMFORMER_ID | number | 19 | 0 | 否 | 是 |
| 确认人编码 | COMFORMER_NO | variableMultibyte | 16 |  | 否 | 是 |
| 确认人名称 | COMFORMER_NAME | variableMultibyte | 32 |  | 否 | 是 |
| 确认时间 | COMFORMED_AT | dateTime |  |  | 否 | 是 |
| 确认描述 | COMFORMED_DESC | variableMultibyte | 256 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_DOC_TASK（检查医生任务）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查医生任务标识 | EXAM_DOC_TASK_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 医师排班字段标识 | DOC_SCHEDULE_DIC_ID | number | 19 | 0 | 否 | 是 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 任务执行者标识 | TASK_EXECUTOR_BY | number | 19 | 0 | 否 | 是 |
| 任务分配时间 | TASK_ASSIGNMENT_AT | dateTime |  |  | 否 | 是 |
| 医生任务状态 | DOC_TASK_STATUS | number | 19 | 0 | 否 | 是 |
| 检查任务状态 | EXAM_TASK_STATUS | number | 19 | 0 | 否 | 是 |
| 医生任务工作量 | DOC_TASK_WORKLOAD | number | 19 | 2 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改人员名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_ENCOUNTER（检查入口）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查入口标识 | EXAM_ENCOUNTER_ID | number | 19 | 0 | 是 | 否 |
| 业务角色标识 | BIZ_ROLE_ID | number | 19 | 0 | 否 | 是 |
| 病人编码 | PATIENT_NO | variableMultibyte | 64 |  | 否 | 是 |
| 就诊标识编码 | ENCOUNTER_NO | variableMultibyte | 64 | 0 | 否 | 是 |
| 就诊登记流水号 | ENC_REG_SEQ_NO | variableMultibyte | 64 | 0 | 否 | 是 |
| 系统来源标识 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 检查业务时间 | EXAM_ENCOUNTER_AT | dateTime | 0 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_EQUIPMENT_OPERATION（检查设备运营）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查设备运营标识 | EXAM_EQUIPMENT_OPERATION_ID | number | 19 | 0 | 是 | 否 |
| 设备标识 | EXAM_EQUIPMENT_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 当班用户标识 | WORKING_USER_BY | number | 19 | 0 | 否 | 是 |
| 启用标志 | ENABLED_FLAG | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_HISTORY（检查历史变更）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查历史标识 | EXAM_HISTORY_ID | number | 19 | 0 | 是 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 快照标识 | FROM_ID | number | 19 | 0 | 否 | 是 |
| 历史数据类型 | HISTORY_TYPE | variableMultibyte | 100 | 0 | 否 | 是 |
| 历史数据快照 | HISTORY_VALUE | vmbtmax | 0 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_IMG_FILM（检查影像胶片）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查影像胶片标识 | EXAM_IMG_FILM_ID | number | 19 | 0 | 是 | 否 |
| 设备执行过程步骤标识 | MODALITY_PERF_PROC_STEP_ID | number | 19 | 0 | 否 | 否 |
| 胶片检查UID | FILM_STUDY_UID | variableMultibyte | 128 |  | 否 | 是 |
| 胶片序列UID | FILM_SERIES_UID | variableMultibyte | 128 |  | 否 | 是 |
| 胶片图像UID | FILM_IMAGE_UID | variableMultibyte | 128 |  | 否 | 是 |
| 胶片类型代码 | FILM_TYPE_CODE | number | 19 | 0 | 否 | 是 |
| 胶片尺寸编码 | FILM_SIZE_NO | variableMultibyte | 64 |  | 否 | 是 |
| 胶片张数 | FILM_COUNT | integer |  |  | 否 | 是 |
| 胶片打印状态 | FILM_PRINT_STATUS | number | 19 | 0 | 否 | 是 |
| 胶片打印次数 | FILM_PRINT_TIMES | integer |  |  | 否 | 是 |
| 胶片打印时间 | FILM_PRINT_AT | dateTime |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_IMG_RELATIONSHIP（检查影像关系）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查影像关系标识 | EXAM_IMG_RELATIONSHIP_ID | number | 19 | 0 | 是 | 否 |
| 设备执行过程步骤标识 | MODALITY_PERF_PROC_STEP_ID | number | 19 | 0 | 否 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_OTHER_RESULT（报告其他结果）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查其他结果标识 | EXAM_OTHER_RESULT_ID | number | 19 | 0 | 是 | 否 |
| 检查报告标识 | EXAM_REPORT_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 报告项编码 | REPORT_ITEM_NO | variableMultibyte | 32 | 0 | 否 | 是 |
| 报告项名称 | REPORT_ITEM_NAME | variableMultibyte | 64 | 0 | 否 | 是 |
| 报告项结果 | REPORT_ITEM_RESULT | vmbtmax | 0 | 0 | 否 | 是 |
| 报告项参考值 | REPORT_ITEM_REF_VALUE | variableMultibyte | 128 | 0 | 否 | 是 |
| 报告项结果高低值状态 | REPORT_ITEM_STATUS | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_PATIENT_TECH_NO（检查患者医技号）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查患者医技号标识 | EXAM_PATIENT_TECH_NO_ID | number | 19 | 0 | 是 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 医技号 | TECH_NO | variableMultibyte | 20 | 0 | 否 | 是 |
| 业务角色标识 | BIZ_ROLE_ID | number | 19 | 0 | 否 | 否 |
| 检查类型标识 | EXAM_CATEGORY_ID | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_PRINT（检查打印）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查打印操作标识 | EXAM_PRINT_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 打印文件编码 | PRINT_FILE_NO | variableMultibyte | 64 | 0 | 否 | 是 |
| 打印文件名称 | PRINT_FILE_NAME | variableMultibyte | 100 | 0 | 否 | 是 |
| 检查类别与打印文件关系标识 | EXAM_CATEGORY_PRINTFILE_ID | number | 19 | 0 | 否 | 是 |
| 打印人标识 | PRINTER_BY | number | 19 | 0 | 否 | 是 |
| 打印时间 | PRINTED_AT | dateTime | 0 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_REGISTER_ITEM（检查登记项目）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查登记项目标识 | EXAM_REGISTER_ITEM_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 检查项目字典标识 | EXAM_ITEM_DIC_ID | number | 19 | 0 | 否 | 是 |
| 检查项目名称 | EXAM_ITEM_NAME | variableMultibyte | 256 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_REPORT（检查报告）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查报告标识 | EXAM_REPORT_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 报告书写医生标识 | WRITER_BY | number | 19 | 0 | 否 | 是 |
| 报告书写医生编码 | WRITER_NO | variableMultibyte | 32 |  | 否 | 是 |
| 报告书写者名称 | WRITER_NAME | variableMultibyte | 32 | 0 | 否 | 是 |
| 报告书写时间 | WRITE_AT | dateTime |  |  | 否 | 是 |
| 报告医生标识 | REPORTER_BY | number | 19 | 0 | 否 | 是 |
| 报告医生编码 | REPORTER_NO | variableMultibyte | 32 |  | 否 | 是 |
| 报告医生名称 | REPORTER_NAME | variableMultibyte | 32 | 0 | 否 | 是 |
| 报告时间 | REPORT_AT | dateTime | 0 | 0 | 否 | 是 |
| 审核医生标识 | REVIEWER_BY | number | 19 | 0 | 否 | 是 |
| 审核医生编码 | REVIEWER_NO | variableMultibyte | 32 |  | 否 | 是 |
| 审核医生名称 | REVIEWER_NAME | variableMultibyte | 32 | 0 | 否 | 是 |
| 审核时间 | REVIEW_AT | dateTime | 0 | 0 | 否 | 是 |
| 二审医生标识 | SECOND_REVIEWER_BY | number | 19 | 0 | 否 | 是 |
| 二审医生名称 | SECOND_REVIEWER_NAME | variableMultibyte | 32 | 0 | 否 | 是 |
| 二审时间 | SECOND_REVIEW_AT | dateTime | 0 | 0 | 否 | 是 |
| 发布医生标识 | PUBLISHER_BY | number | 19 | 0 | 否 | 是 |
| 发布人名称 | PUBLISHER_NAME | variableMultibyte | 32 | 0 | 否 | 是 |
| 发布时间 | PUBLIC_AT | dateTime | 0 | 0 | 否 | 是 |
| 观察记录纯文本 | OBSERVATION_TEXT | vmbtmax | 0 | 0 | 否 | 是 |
| 观察记录富文本 | OBSERVATION_HTML | vmbtmax | 0 | 0 | 否 | 是 |
| 检查所见纯文本 | EXAM_FINDINGS_PLAIN_TEXT | vmbtmax | 0 | 0 | 否 | 是 |
| 检查所见富文本 | EXAM_FINDINGS_RICH_TEXT | vmbtmax | 0 | 0 | 否 | 是 |
| 检查结论纯文本 | EXAM_CONCLUSION_PLAIN_TEXT | vmbtmax | 0 | 0 | 否 | 是 |
| 检查结论富文本 | EXAM_CONCLUSION_RICH_TEXT | vmbtmax | 0 | 0 | 否 | 是 |
| 阴阳性代码 | NEG_POS_CODE | variableMultibyte | 10 | 0 | 否 | 是 |
| 检查传报类型 | EXAM_CONTAGION_TYPE | variableMultibyte | 50 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_REQUISITION（检查申请）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查申请标识 | EXAM_REQUISITION_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 申请单标识编码 | EXAM_REQUISITION_NO | variableMultibyte | 64 | 0 | 否 | 是 |
| 检查申请单内容 | EXAM_REQUISITION_CONTENT | variableCharacters | 8000 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_SCHEDULE_TASK（检查计划任务）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查计划任务标识 | EXAM_SCHEDULE_TASK_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 是 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 否 |
| 计划任务分类 | SCHEDULE_TASK_CATEGORY | variableMultibyte | 50 |  | 否 | 否 |
| 计划任务子分类 | SCHEDULE_TASK_SUBCATEGORY | variableMultibyte | 50 |  | 否 | 是 |
| 计划任务名称 | SCHEDULE_TASK_NAME | variableMultibyte | 50 |  | 否 | 否 |
| 计划任务描述 | SCHEDULE_TASK_DESC | variableMultibyte | 2000 |  | 否 | 是 |
| 计划任务截止时间 | SCHEDULE_TASK_EXPIRED_AT | dateTime |  |  | 否 | 是 |
| 计划任务周期 | SCHEDULE_TASK_CYCLE | number | 19 | 0 | 否 | 是 |
| 计划任务计划时间 | SCHEDULE_TASK_PLANNED_AT | dateTime |  |  | 否 | 否 |
| 计划任务脚本类型 | SCHEDULE_TASK_SCRIPT_TYPE | variableMultibyte | 50 |  | 否 | 否 |
| 计划任务脚本内容 | SCHEDULE_TASK_SCRIPT | variableCharacters | 8000 |  | 否 | 否 |
| 计划任务状态编码 | SCHEDULE_TASK_STATUS_NO | variableMultibyte | 50 |  | 否 | 否 |
| 计划任务执行时间 | SCHEDULE_TASK_EXECUTED_AT | dateTime |  |  | 否 | 是 |
| 计划任务完成时间 | SCHEDULE_TASK_COMPLETED_AT | dateTime |  |  | 否 | 是 |
| 计划任务失败描述 | SCHEDULE_TASK_FAIL_DESC | variableCharacters | 8000 |  | 否 | 是 |
| 最大重试次数 | MAX_RETRY_COUNT | number | 19 | 0 | 否 | 是 |
| 重试次数 | RETRY_COUNT | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_SCHEDULE_TASK_HISTORY（历史检查计划任务）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 历史检查计划任务标识 | EXAM_SCHEDULE_TASK_HISTORY_ID | number | 19 | 0 | 是 | 否 |
| 检查计划任务标识 | EXAM_SCHEDULE_TASK_ID | number | 19 | 0 | 否 | 是 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 是 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 否 |
| 计划任务分类 | SCHEDULE_TASK_CATEGORY | variableMultibyte | 50 |  | 否 | 否 |
| 计划任务子分类 | SCHEDULE_TASK_SUBCATEGORY | variableMultibyte | 50 |  | 否 | 是 |
| 计划任务名称 | SCHEDULE_TASK_NAME | variableMultibyte | 50 |  | 否 | 否 |
| 计划任务描述 | SCHEDULE_TASK_DESC | variableMultibyte | 2000 |  | 否 | 是 |
| 计划任务截止时间 | SCHEDULE_TASK_EXPIRED_AT | dateTime |  |  | 否 | 是 |
| 计划任务周期 | SCHEDULE_TASK_CYCLE | number | 19 | 0 | 否 | 是 |
| 计划任务计划时间 | SCHEDULE_TASK_PLANNED_AT | dateTime |  |  | 否 | 否 |
| 计划任务脚本类型 | SCHEDULE_TASK_SCRIPT_TYPE | variableMultibyte | 50 |  | 否 | 否 |
| 计划任务脚本内容 | SCHEDULE_TASK_SCRIPT | variableCharacters | 8000 |  | 否 | 否 |
| 计划任务状态编码 | SCHEDULE_TASK_STATUS_NO | variableMultibyte | 50 |  | 否 | 否 |
| 计划任务执行时间 | SCHEDULE_TASK_EXECUTED_AT | dateTime |  |  | 否 | 是 |
| 计划任务完成时间 | SCHEDULE_TASK_COMPLETED_AT | dateTime |  |  | 否 | 是 |
| 计划任务失败描述 | SCHEDULE_TASK_FAIL_DESC | variableCharacters | 8000 |  | 否 | 是 |
| 最大重试次数 | MAX_RETRY_COUNT | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 重试次数 | RETRY_COUNT | number | 19 | 0 | 否 | 是 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_SELECT_ATTACHMENT（检查选择附件）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查选择附件标识 | EXAM_SELECT_ATTACHMENT_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 检查附件标识 | EXAM_ATTACHMENT_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 排序号 | SEQ_NO | integer | 0 | 0 | 否 | 是 |
| 备注 | REMARK | variableMultibyte | 200 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_SETTINGS（检查个性设置）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查个性设置标识 | EXAM_SETTINGS_ID | number | 19 | 0 | 是 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 设置项关键词 | SETTING_ITEM_KEY | variableMultibyte | 256 |  | 否 | 是 |
| 设置项范围编码 | SETTING_ITEM_DOMAIN_NO | variableMultibyte | 16 |  | 否 | 是 |
| 设置项范围名称 | SETTING_ITEM_DOMAIN_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 设置项分组 | SETTING_ITEM_SECTION | variableMultibyte | 64 |  | 否 | 是 |
| 设置项实体 | SETTING_ITEM_ENTRY | variableMultibyte | 256 |  | 否 | 是 |
| 设置项数据类型 | SETTING_ITEM_DATA_TYPE | variableMultibyte | 16 |  | 否 | 是 |
| 默认值 | DEFAULT_VALUE | variableCharacters | 8000 |  | 否 | 是 |
| 私人用户标识 | PRIVATE_BY | number | 19 | 0 | 否 | 是 |
| 可见标志 | VISIBLE_FLAG | number | 19 | 0 | 否 | 是 |
| 排序序号 | SEQ_NO | shortInteger |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_SIGNATURE（检查签名）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查签名标识 | EXAM_SIGNATURE_ID | number | 19 | 0 | 是 | 否 |
| 用户标识 | USER_ID | number | 19 | 0 | 否 | 是 |
| 用户编码 | USER_NO | variableMultibyte | 32 |  | 否 | 是 |
| 签名文件 | SIGNATURE_FILE | vmbtmax | max |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_TASK（检查任务）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 是 | 否 |
| 检查入口标识 | EXAM_ENCOUNTER_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 就诊类型编码 | ENCOUNTER_TYPE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 姓名 | FULL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 出生日期 | BIRTH_DATE | date |  |  | 否 | 是 |
| 性别代码 | GENDER_CODE | number | 19 | 0 | 否 | 是 |
| 电话号码 | TELEPHONE_NO | variableMultibyte | 24 |  | 否 | 是 |
| 地址（工作单位或家庭住址） | ADDRESS | variableMultibyte | 128 |  | 否 | 是 |
| 身份证件号码 | IDCARD_NO | variableMultibyte | 18 |  | 否 | 是 |
| 身份证件类别代码 | IDCARD_TYPE_CODE | number | 19 | 0 | 否 | 是 |
| 年龄 | AGE | variableMultibyte | 32 |  | 否 | 是 |
| 年龄（年） | AGE_YEARS | number | 19 | 0 | 否 | 是 |
| 年龄（月） | AGE_MONTHS | number | 10 | 2 | 否 | 是 |
| 年龄（天） | AGE_DAYS | number | 19 | 0 | 否 | 是 |
| 民族代码 | NATION_CODE | number | 19 | 0 | 否 | 是 |
| 民族名称 | NATION_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 就诊卡号 | CARD_NO | variableMultibyte | 32 |  | 否 | 是 |
| 就诊卡类型代码 | CARD_TYPE_CODE | number | 19 | 0 | 否 | 是 |
| 住院号 | ADMISSION_NUMBER | variableMultibyte | 256 | 0 | 否 | 是 |
| 病区标识 | WARD_ID | number | 19 | 0 | 否 | 是 |
| 病区编码 | WARD_NO | variableMultibyte | 64 |  | 否 | 是 |
| 病区名称 | WARD_NAME | variableMultibyte | 50 | 0 | 否 | 是 |
| 床位编号 | BED_NO | variableMultibyte | 32 | 0 | 否 | 是 |
| 设备标识 | EXAM_EQUIPMENT_ID | number | 19 | 0 | 否 | 是 |
| 设备名称 | EQUIPMENT_NAME | variableMultibyte | 40 | 0 | 否 | 是 |
| 检查类别标识 | EXAM_CATEGORY_ID | number | 19 | 0 | 否 | 是 |
| 检查类别名称 | EXAM_CATEGORY_NAME | variableMultibyte | 50 | 0 | 否 | 是 |
| 条码编号 | LABEL_NO | variableMultibyte | 32 | 0 | 否 | 是 |
| 医技号 | TECH_NO | variableMultibyte | 20 | 0 | 否 | 是 |
| 预约医生标识 | APPOINTMENT_BY | number | 19 | 0 | 否 | 是 |
| 预约医生名称 | APPOINTMENT_NAME | variableMultibyte | 32 |  | 否 | 是 |
| 登记医生标识 | REGISTER_BY | number | 19 | 0 | 否 | 是 |
| 登记医生名称 | REGISTER_NAME | variableMultibyte | 32 | 0 | 否 | 是 |
| 登记签到时间 | REGISTER_AT | dateTime | 0 | 0 | 否 | 是 |
| 申请科室标识 | APPLY_DEPT_ID | number | 19 | 0 | 否 | 是 |
| 申请科室编码 | APPLY_DEPT_NO | variableMultibyte | 64 |  | 否 | 是 |
| 申请科室名称 | APPLY_DEPT_NAME | variableMultibyte | 50 | 0 | 否 | 是 |
| 申请时间 | APPLY_AT | dateTime | 0 | 0 | 否 | 是 |
| 申请医生标识 | APPLY_DOC_ID | number | 19 | 0 | 否 | 是 |
| 申请医生编码 | APPLY_DOC_NO | variableMultibyte | 64 |  | 否 | 是 |
| 申请医生名称 | APPLY_DOC_NAME | variableMultibyte | 32 | 0 | 否 | 是 |
| 临床诊断描述 | CLINIC_DIAG_DESC | variableMultibyte | 1024 |  | 否 | 是 |
| 急查标志 | URGENT_FLAG | number | 19 | 0 | 否 | 是 |
| 特殊标识编码 | SPECIAL_IDENTIFICATION_NO | variableMultibyte | 64 |  | 否 | 是 |
| 检查任务状态 | EXAM_TASK_STATUS | number | 19 | 0 | 否 | 是 |
| 确收编码 | CONFIRMED_NO | variableMultibyte | 32 |  | 否 | 是 |
| 含有胶片费用 | IS_CLUDING_FILM_FEE | number | 19 | 0 | 否 | 是 |
| 检查影像数量 | EXAM_IMAGE_COUNT | integer | 0 | 0 | 否 | 是 |
| 影像创建时间 | IMAGE_CREATED_AT | dateTime | 0 | 0 | 否 | 是 |
| 影像入库时间 | IMAGE_ENTER_AT | dateTime | 0 | 0 | 否 | 是 |
| 检查协同状态 | EXAM_ASSIST_STATUS | number | 19 | 0 | 否 | 是 |
| 删除操作员标识 | DELETED_BY | number | 19 | 0 | 否 | 是 |
| 删除人名称 | DELETED_NAME | variableMultibyte | 100 | 0 | 否 | 是 |
| 删除时间 | DELETED_AT | dateTime | 0 | 0 | 否 | 是 |
| 锁定标志 | LOCK_FLAG | number | 19 | 0 | 否 | 是 |
| 锁定用户标识 | LOCK_BY | number | 19 | 0 | 否 | 是 |
| 锁定人名称 | LOCK_NAME | variableMultibyte | 100 | 0 | 否 | 是 |
| 锁定计算机 | LOCK_PC | variableMultibyte | 50 | 0 | 否 | 是 |
| 危急值报告标识 | CV_REPORT_ID | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_TASK_COMMENT（检查任务留言）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查任务留言标识 | EXAM_TASK_COMMENT_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 留言文本 | COMMENT_TEXT | variableMultibyte | 1024 |  | 否 | 是 |
| 留言来源模块名称 | COMMENT_SOURCE_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建人员名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改人员名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_TASK_COMMENT_TRACE（检查任务留言跟踪）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查任务消息已读标识 | EXAM_TASK_COMMENT_TRACE_ID | number | 19 | 0 | 是 | 否 |
| 检查任务留言标识 | EXAM_TASK_COMMENT_ID | number | 19 | 0 | 否 | 否 |
| 已读用户 | READ_BY | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建人员名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改人员名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_TECHNOLOGY（检查技术）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 技术信息标识 | EXAM_TECHNOLOGY_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 检查方法 | EXAM_METHOD | variableMultibyte | 2000 |  | 否 | 是 |
| 注射人标识 | INJECTION_BY | number | 19 | 0 | 否 | 是 |
| 注射人名称 | INJECTION_NAME | variableMultibyte | 32 | 0 | 否 | 是 |
| 指导医生标识 | INSTRUCTOR_BY | number | 19 | 0 | 否 | 是 |
| 指导医生名称 | INSTRUCTOR_NAME | variableMultibyte | 32 | 0 | 否 | 是 |
| 技术员标识 | TECHNICIAN_BY | number | 19 | 0 | 否 | 是 |
| 技术员名称 | TECHNICIAN_NAME | variableMultibyte | 32 | 0 | 否 | 是 |
| 检查完成时间 | EXAM_COMPLETION_AT | dateTime | 0 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_TRIAGE_TASK（检查分诊任务）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查分诊任务标识 | EXAM_TRIAGE_TASK_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 检查设备标识 | EXAM_EQUIPMENT_ID | number | 19 | 0 | 否 | 是 |
| 检查分诊队列标识 | EXAM_TRIAGE_QUEUE_ID | number | 19 | 0 | 否 | 是 |
| 分诊队列名称 | TRIAGE_QUEUE_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 分诊队列前缀 | TRIAGE_QUEUE_PREFIX | variableMultibyte | 16 |  | 否 | 是 |
| 上下午前缀 | TRIAGE_QUEUE_AP_PREFIX | variableMultibyte | 16 |  | 否 | 是 |
| 分诊队列排序号序 | TRIAGE_QUEUE_SEQ_NO | integer |  |  | 否 | 是 |
| 分诊诊间排序号序 | TRIAGE_ROOM_SEQ_NO | integer |  |  | 否 | 是 |
| 分诊任务截止时间 | TRIAGE_TASK_DEADLINE_AT | dateTime |  |  | 否 | 是 |
| 分诊队列号 | TRIAGE_QUEUE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 分诊任务状态 | TRIAGE_TASK_STATUS | number | 19 | 0 | 否 | 是 |
| 分诊任务暂停标志 | TRIAGE_TASK_SUSPEND_FLAG | number | 19 | 0 | 否 | 是 |
| 分诊任务候诊时间 | TRIAGE_TASK_WAITING_AT | dateTime |  |  | 否 | 是 |
| 分诊任务候诊操作者 | TRIAGE_TASK_WAITING_BY | number | 19 | 0 | 否 | 是 |
| 分诊任务开始检查时间 | TRIAGE_TASK_START_AT | dateTime |  |  | 否 | 是 |
| 分诊任务开始检查操作者 | TRIAGE_TASK_START_BY | number | 19 | 0 | 否 | 是 |
| 分诊任务结束检查时间 | TRIAGE_TASK_END_AT | dateTime |  |  | 否 | 是 |
| 分诊任务结束检查操作者 | TRIAGE_TASK_END_BY | number | 19 | 0 | 否 | 是 |
| 分诊任务优先级代码 | TRIAGE_TASK_PRIORITY_CODE | number | 19 | 0 | 否 | 是 |
| 分诊任务呼叫次数 | TRIAGE_TASK_CALL_TIMES | integer |  |  | 否 | 是 |
| 分诊任务呼叫操作者 | TRIAGE_TASK_CALLER_BY | number | 19 | 0 | 否 | 是 |
| 分诊任务删除者标识 | TRIAGE_TASK_DELETED_BY | number | 19 | 0 | 否 | 是 |
| 过号次数 | OVER_NO_TIMES | integer |  |  | 否 | 是 |
| 分诊任务分类代码 | TRIAGE_TASK_TYPE_CODE | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建者标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建者名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改者标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改者名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## MODALITY_PERF_PROC_STEP（设备执行过程步骤）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 设备执行过程步骤标识 | MODALITY_PERF_PROC_STEP_ID | number | 19 | 0 | 是 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| PPS检查唯一值 | PPS_STUDYUID | variableMultibyte | 128 | 0 | 否 | 是 |
| PPS开始时间 | PPS_START_AT | dateTime | 0 | 0 | 否 | 是 |
| PPS结束时间 | PPS_END_AT | dateTime | 0 | 0 | 否 | 是 |
| 检查描述 | STUDY_DESCRIPTION | variableMultibyte | 128 | 0 | 否 | 是 |
| 影像数量 | IMAGE_COUNT | integer | 0 | 0 | 否 | 是 |
| Accession编号 | ACCESSION_NO | variableMultibyte | 100 | 0 | 否 | 是 |
| 医技号 | TECH_NO | variableMultibyte | 20 | 0 | 否 | 是 |
| 患者英文名 | ENGLISH_NAME | variableMultibyte | 64 | 0 | 否 | 是 |
| 设备名称 | EQUIPMENT_NAME | variableMultibyte | 64 | 0 | 否 | 是 |
| 执行医师名称 | PERF_PHYSICIAN_NAME | variableMultibyte | 50 | 0 | 否 | 是 |
| 影像类型 | PPS_MODALITY | variableMultibyte | 64 | 0 | 否 | 是 |
| 影像部位 | IMAGE_BODY_PART | variableMultibyte | 100 | 0 | 否 | 是 |
| 影像检查时间 | IMAGE_STUDY_AT | dateTime | 0 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## SCHEDULED_PROC_STEP（预约过程步骤）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 预约过程步骤标识 | SCHEDULED_PROC_STEP_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 预约过程步骤编号 | SPS_NO | variableMultibyte | 64 | 0 | 否 | 是 |
| 应用实体名 | SPS_AE_TITLE | variableMultibyte | 64 | 0 | 否 | 是 |
| 开始时间 | SPS_START_AT | dateTime | 0 | 0 | 否 | 是 |
| 物理名称 | SPS_PHYSICIANS_NAME | variableMultibyte | 64 | 0 | 否 | 是 |
| 影像类型 | SPS_MODALITY | variableMultibyte | 64 | 0 | 否 | 是 |
| 协议描述 | SPS_DESCRIPTION | variableMultibyte | 128 | 0 | 否 | 是 |
| 协议对应代码 | SPS_TRGT_CODE | variableMultibyte | 128 | 0 | 否 | 是 |
| 协议版本 | SPS_VERSION | variableMultibyte | 128 | 0 | 否 | 是 |
| 协议设计者 | SPS_DESIGNATOR | variableMultibyte | 128 | 0 | 否 | 是 |
| 协议代码注释 | SPS_MEANING | variableMultibyte | 128 | 0 | 否 | 是 |
| 请求过程编号 | RP_NO | variableMultibyte | 32 | 0 | 否 | 是 |
| 请求过程检查唯一值 | RP_STUDYUID | variableMultibyte | 255 | 0 | 否 | 是 |
| 请求过程描述 | RP_DESCRIPTION | variableMultibyte | 128 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## TECHNOLOGY_OTHER_INFO（技术其他信息）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 技术其他信息标识 | TECHNOLOGY_OTHER_INFO_ID | number | 19 | 0 | 是 | 否 |
| 技术信息标识 | EXAM_TECHNOLOGY_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 技术项编码 | TECHNOLOGY_ITEM_NO | variableMultibyte | 32 | 0 | 否 | 是 |
| 技术项名称 | TECHNOLOGY_ITEM_NAME | variableMultibyte | 64 | 0 | 否 | 是 |
| 技术项结果 | TECHNOLOGY_ITEM_RESULT | variableMultibyte | 1024 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_PERIPHERAL_SETTING（检查外围设备设置）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查外围设备设置标识 | EXAM_PERIPHERAL_SETTING_ID | number | 19 | 0 | 是 | 否 |
| 检查分诊外围设备标识 | EXAM_TRIAGE_PERIPHERAL_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 外围设备类型 | PERIPHERAL_TYPE | variableMultibyte | 64 |  | 否 | 是 |
| 外围设备配置名称 | PERIPHERAL_SETTING_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 外围设置配置logo | PERIPHERAL_SETTING_LOGO | variableCharacters | 8000 |  | 否 | 是 |
| 外围设备配置内容 | PERIPHERAL_SETTING_CONTENT | variableCharacters | 8000 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_TRIAGE_PERIPHERAL（检查分诊外围设备）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查分诊外围设备标识 | EXAM_TRIAGE_PERIPHERAL_ID | number | 19 | 0 | 是 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 分诊外围设备IP | TRIAGE_PERIPHERAL_IP | variableMultibyte | 32 |  | 否 | 是 |
| 分诊外围设备主机名 | TRIAGE_PERIPHERAL_HOST_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_CONSULTANT（检查会诊医生）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查会诊医生标识 | EXAM_CONSULTANT_ID | number | 19 | 0 | 是 | 否 |
| 检查会诊标识 | EXAM_CONSULTATION_ID | number | 19 | 0 | 否 | 否 |
| 会诊医生标识 | CONSULTANT_BY | number | 19 | 0 | 否 | 是 |
| 会诊医生名称 | CONSULTANT_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 排序序号 | SEQ_NO | shortInteger |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_CONSULTATION（检查会诊）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查会诊标识 | EXAM_CONSULTATION_ID | number | 19 | 0 | 是 | 否 |
| 检查任务归类标识 | EXAM_TASK_CLASSIFY_ID | number | 19 | 0 | 否 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 检查类别标识 | EXAM_CATEGORY_ID | number | 19 | 0 | 否 | 是 |
| 会诊主持人标识 | CONSULTATION_HOST_BY | number | 19 | 0 | 否 | 是 |
| 会诊主持人名称 | CONSULTATION_HOST_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 会诊时间 | CONSULTATION_AT | dateTime |  |  | 否 | 是 |
| 会诊发言内容 | CONSULTATION_SPEECH_CONTENT | variableMultibyte | 4000 |  | 否 | 是 |
| 会诊读片小结 | IMAGE_READING_SUMMARY | variableMultibyte | 2000 |  | 否 | 是 |
| 会诊结论 | CONSULTATION_CONCLUSION | variableMultibyte | 2000 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_FOLLOW_UP（检查随访）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查随访标识 | EXAM_FOLLOW_UP_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 检查任务归类标识 | EXAM_TASK_CLASSIFY_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 检查类别标识 | EXAM_CATEGORY_ID | number | 19 | 0 | 否 | 是 |
| 阴阳性代码 | NEG_POS_CODE | variableMultibyte | 10 | 0 | 否 | 是 |
| 随访时间 | FOLLOW_UP_AT | dateTime |  |  | 否 | 是 |
| 随访人员标识 | FOLLOW_UP_BY | number | 19 | 0 | 否 | 是 |
| 随访人员名称 | FOLLOW_UP_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 随访描述 | FOLLOW_UP_DESC | variableMultibyte | 4000 |  | 否 | 是 |
| 随访结果 | FOLLOW_UP_RESULT | variableMultibyte | 64 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_FOLLOW_UP_ELEMENT（检查随访元素信息）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查随访元素信息标识 | EXAM_FOLLOW_UP_ELEMENT_ID | number | 19 | 0 | 是 | 否 |
| 检查随访标识 | EXAM_FOLLOW_UP_ID | number | 19 | 0 | 否 | 否 |
| 随访元素编码 | FOLLOW_UP_ELEMENT_NO | variableMultibyte | 64 |  | 否 | 是 |
| 随访元素内容 | FOLLOW_UP_ELEMENT_VALUE | variableMultibyte | 4000 |  | 否 | 是 |
| 参考标志 | REFERENCE_FLAG | number | 19 | 0 | 否 | 是 |
| 参考报告编码 | REFERENCE_REPORT_NO | variableMultibyte | 64 |  | 否 | 是 |
| 参考报告类型 | REFERENCE_REPORT_CATEGORY | variableMultibyte | 64 |  | 否 | 是 |
| 排序序号 | SEQ_NO | shortInteger |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_TASK_ASSIGNMENT（检查任务分配）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查任务分配标识 | EXAM_TASK_ASSIGNMENT_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 任务分配状态 | EXAM_TASK_ASSIGN_STATUS | number | 19 | 0 | 否 | 是 |
| 任务分配类别代码 | EXAM_TASK_ASSIGN_CATEGORY_CODE | number | 19 | 0 | 否 | 是 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableCharacters | 64 |  | 否 | 是 |
| 分配日期时间 | ASSIGNED_AT | dateTime |  |  | 否 | 是 |
| 分配医生标识 | ASSIGNED_BY | number | 19 | 0 | 否 | 是 |
| 分配医生名称 | ASSIGNED_DOCTOR_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 存在病理标志 | HAVING_PATHOLOGY_FLAG | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_QC_ENTRY（检查质控条目）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查质控组项标识 | EXAM_QC_ENTRY_ID | number | 19 | 0 | 是 | 否 |
| 检查质控分组标识 | EXAM_QC_GROUP_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 质控条目名称 | QC_ENTRY_NAME | variableMultibyte | 256 |  | 否 | 是 |
| 质控条目分数 | QC_ENTRY_SCORE | number | 19 | 0 | 否 | 是 |
| 质控条目描述 | QC_ENTRY_DESC | variableMultibyte | 4000 |  | 否 | 是 |
| 排序序号 | SEQ_NO | shortInteger |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_QC_GROUP（检查质控分组）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查质控分组标识 | EXAM_QC_GROUP_ID | number | 19 | 0 | 是 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 质控分组名称 | QC_GROUP_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 质控分组分类编码 | QC_GROUP_CATEGORY_NO | variableMultibyte | 64 |  | 否 | 是 |
| 质控分组分值标准编码 | QC_GROUP_SCORE_STANDARD_NO | variableMultibyte | 32 |  | 否 | 是 |
| 排序序号 | SEQ_NO | shortInteger |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_QC_GROUP_EVALUATION（检查质控分组评价定义）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查质控分组评价标识 | EXAM_QC_GROUP_EVALUATION_ID | number | 19 | 0 | 是 | 否 |
| 检查质控分组标识 | EXAM_QC_GROUP_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 质控分组评价编码 | QC_GROUP_EVALUATION_NO | variableMultibyte | 64 |  | 否 | 是 |
| 下限关系符 | LOWER_LIMIT_RELATION | variableMultibyte | 32 |  | 否 | 是 |
| 下限值 | LOWER_LIMIT_VALUE | number | 19 | 0 | 否 | 是 |
| 上限关系符 | UPPER_LIMIT_RELATION | variableMultibyte | 32 |  | 否 | 是 |
| 上限值 | UPPER_LIMIT_VALUE | number | 19 | 0 | 否 | 是 |
| 质控分组评价描述 | QC_GROUP_EVALUATION_DESC | variableMultibyte | 1024 |  | 否 | 是 |
| 排序序号 | SEQ_NO | shortInteger |  |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_QC_ITEM（检查质控项目）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查质控项目标识 | EXAM_QC_ITEM_ID | number | 19 | 0 | 是 | 否 |
| 检查质控项目组标识 | EXAM_QC_ITEM_GROUP_ID | number | 19 | 0 | 否 | 否 |
| 检查项目字典标识 | EXAM_ITEM_DIC_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 检查项目名称 | EXAM_ITEM_NAME | variableMultibyte | 50 |  | 否 | 是 |
| 检查类别标识 | EXAM_CATEGORY_ID | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_QC_ITEM_ENTRY（检查质控项目质控条目）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查质控项目质控条目标识 | EXAM_QC_ITEM_ENTRY_ID | number | 19 | 0 | 是 | 否 |
| 检查质控组项标识 | EXAM_QC_ENTRY_ID | number | 19 | 0 | 否 | 否 |
| 检查质控项目组标识 | EXAM_QC_ITEM_GROUP_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 质控项目质控条目描述 | QC_ITEM_ENTRY_DESC | variableMultibyte | 4000 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_QC_ITEM_GROUP（检查质控项目组）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查质控项目组标识 | EXAM_QC_ITEM_GROUP_ID | number | 19 | 0 | 是 | 否 |
| 检查质控分组标识 | EXAM_QC_GROUP_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_QC_RECORD（检查质控记录）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查质控记录标识 | EXAM_QC_RECORD_ID | number | 19 | 0 | 是 | 否 |
| 检查任务标识 | EXAM_TASK_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 质控记录等级编码 | QC_RECORD_LEVEL_NO | variableMultibyte | 64 |  | 否 | 是 |
| 质控记录节点编码 | QC_RECORD_NODE_NO | variableMultibyte | 64 |  | 否 | 是 |
| 检查质控分组标识 | EXAM_QC_GROUP_ID | number | 19 | 0 | 否 | 是 |
| 质控分组名称 | QC_GROUP_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 质控分组分类编码 | QC_GROUP_CATEGORY_NO | variableMultibyte | 64 |  | 否 | 是 |
| 质控医师标识 | QC_DOCTOR_BY | number | 19 | 0 | 否 | 是 |
| 质控医师名称 | QC_DOCTOR_NAME | variableMultibyte | 32 |  | 否 | 是 |
| 质控时间 | QC_AT | dateTime |  |  | 否 | 是 |
| 质控记录状态编码 | QC_RECORD_STATUS_NO | variableMultibyte | 32 |  | 否 | 是 |
| 质控记录分组得分 | QC_RECORD_GROUP_SCORE | number | 19 | 0 | 否 | 是 |
| 质控分组评价编码 | QC_GROUP_EVALUATION_NO | variableMultibyte | 64 |  | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |

---

## EXAM_QC_RECORD_SCORE（检查质控记录分值情况）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 检查质控记录分值标识 | EXAM_QC_RECORD_SCORE_ID | number | 19 | 0 | 是 | 否 |
| 检查质控记录标识 | EXAM_QC_RECORD_ID | number | 19 | 0 | 否 | 否 |
| 系统来源编码 | SYSTEM_SOURCE_NO | variableMultibyte | 32 |  | 否 | 是 |
| 质控条目名称 | QC_ENTRY_NAME | variableMultibyte | 256 |  | 否 | 是 |
| 质控条目分数 | QC_ENTRY_SCORE | number | 19 | 0 | 否 | 是 |
| 质控项目质控条目描述 | QC_ITEM_ENTRY_DESC | variableMultibyte | 4000 |  | 否 | 是 |
| 质控项目分值处理模式 | QC_ITEM_SCORE_MODE | variableMultibyte | 64 |  | 否 | 是 |
| 质控项目结果值 | QC_ITEM_RESULT | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 医院名称 | HOSPITAL_NAME | variableMultibyte | 128 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 创建用户标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 创建用户名称 | CREATED_NAME | variableMultibyte | 64 |  | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改用户标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改用户名称 | MODIFIED_NAME | variableMultibyte | 64 |  | 否 | 是 |
