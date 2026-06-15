# WiNEX MY

共 12 张表

---

## ACCOUNT（账号）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 账户标识 | ACCOUNT_ID | number | 19 | 0 | 是 | 否 |
| 账户最后登录标识 | ACCOUNT_LAST_LOGIN_ID | number | 19 | 0 | 否 | 是 |
| 登录名 | LOGIN_NAME | variableCharacters | 50 |  | 否 | 是 |
| 登录密码 | LOGIN_PASSWORD | variableCharacters | 1024 |  | 否 | 否 |
| 登录密码失效日期时间 | LOGIN_PASSWORD_EXPIRED_AT | dateTime |  |  | 否 | 是 |
| 用户名称 | USER_NAME | variableCharacters | 50 |  | 否 | 是 |
| 用户手机号 | USER_MOBILE | variableCharacters | 18 |  | 否 | 否 |
| 用户邮箱 | USER_EMAIL | variableCharacters | 255 |  | 否 | 是 |
| 用户性别代码 | USER_GENDER_CODE | number | 19 | 0 | 否 | 是 |
| 用户生日 | USER_BIRTHDAY | dateTime |  |  | 否 | 是 |
| 用户头像 | USER_AVATAR | variableCharacters | 1024 |  | 否 | 是 |
| 账户失效时间 | ACCOUNT_EXPIRED_AT | dateTime |  |  | 否 | 是 |
| 账户状态 | ACCOUNT_STATUS | statusType | 19 | 0 | 否 | 否 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建人账号 | CREATED_BY | number | 19 | 0 | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 最后修改人账号 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |

---

## ACCOUNT_LOGIN（账号登录）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 账户登录标识 | ACCOUNT_LOGIN_ID | number | 19 | 0 | 是 | 否 |
| 设备标识 | CLIENT_DEVICE_ID | number | 19 | 0 | 否 | 否 |
| 账户标识 | ACCOUNT_ID | number | 19 | 0 | 否 | 否 |
| 登录日期时间 | LOGIN_AT | dateTime |  |  | 否 | 否 |
| 登录令牌 | LOGIN_TOKEN | variableCharacters | 4096 |  | 否 | 否 |
| 登录令牌失效日期时间 | LOGIN_TOKEN_EXPIRED_AT | dateTime |  |  | 否 | 否 |
| 刷新令牌 | REFRESH_TOKEN | variableCharacters | 4096 |  | 否 | 否 |
| 刷新令牌失效日期时间 | REFRESH_TOKEN_EXPIRED_AT | dateTime |  |  | 否 | 否 |
| 登录IP | LOGIN_IP | variableCharacters | 256 |  | 否 | 是 |
| 程序版本 | APP_VERSION | variableCharacters | 50 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建人账号 | CREATED_BY | number | 19 | 0 | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |

---

## ACCOUNT_ORG_VERIFY（账号机构认证）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 账号机构认证标识 | ACC_ORG_VERIFY_ID | number | 19 | 0 | 是 | 否 |
| 账号标识 | ACCOUNT_ID | number | 19 | 0 | 否 | 否 |
| 认证手机号 | VERIFY_MOBILE | variableCharacters | 14 |  | 否 | 否 |
| 认证所属集团标识 | VERIFY_GROUP_ORG_ID | number | 19 | 0 | 否 | 否 |
| 认证所属分支机构标识 | VERIFY_REGION_ORG_ID | number | 19 | 0 | 否 | 否 |
| 认证员工编号 | VERIFY_EMP_NO | variableCharacters | 64 |  | 否 | 否 |
| 认证员工姓名 | VERIFY_EMP_NAME | variableCharacters | 64 |  | 否 | 否 |
| 机构认证审核状态 | ORG_VERIFIED_STATUS | statusType | 19 | 0 | 否 | 否 |
| 机构认证审核时间 | ORG_VERIFIED__AT | dateTime |  |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建人账号 | CREATED_BY | number | 19 | 0 | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 最后修改人账号 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |

---

## AUTHORIZED_CLIENT（授权客户端）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 客户端标识 | AUTH_CLIENT_ID | number | 19 | 0 | 是 | 否 |
| 客户端名称 | AUTH_CLIENT_NAME | variableCharacters | 50 |  | 否 | 否 |
| 客户端key | AUTH_CLIENT_KEY | variableCharacters | 256 |  | 否 | 否 |
| 客户端密码 | AUTH_CLIENT_SECRET | variableCharacters | 256 |  | 否 | 否 |
| 访问资源 | AUTH_CLIENT_RES | variableCharacters | 2000 |  | 否 | 是 |
| 客户端状态 | AUTH_CLIENT_STATUS | statusType | 19 | 0 | 否 | 否 |
| 响应内容加密标志 | SECRET_CONTENT_FLAG | flagType | 19 | 0 | 否 | 否 |
| 检查授权方式 | CHECK_GRANT_TYPE_CODE | number | 19 | 0 | 否 | 否 |
| 授权范围 | AUTH_SCOPE | variableCharacters | 20 |  | 否 | 是 |
| 授权类型 | AUTH_GRANT_TYPE | variableCharacters | 256 |  | 否 | 是 |
| 失效时间 | EXPIRED_AT | dateTime |  |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建人账号 | CREATED_BY | number | 19 | 0 | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 最后修改人账号 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |

---

## CLIENT_DEVICE（设备）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 设备标识 | CLIENT_DEVICE_ID | number | 19 | 0 | 是 | 否 |
| 设备名称 | CLIENT_DEVICE_NAME | variableCharacters | 50 |  | 否 | 是 |
| 设备类型 | CLIENT_DEVICE_TYPE_CODE | number | 19 | 0 | 否 | 是 |
| 设备序列号 | CLIENT_DEVICE_SERIAL | variableCharacters | 256 |  | 否 | 否 |
| 登录设备ip | CLIENT_DEVICE_IP | variableCharacters | 256 |  | 否 | 是 |
| 状态 | CLIENT_DEVICE_STATUS | statusType | 19 | 0 | 否 | 否 |
| 失效时间 | EXPIRED_AT | dateTime |  |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建人账号 | CREATED_BY | number | 19 | 0 | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 最后修改人账号 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |

---

## IM_GROUP（IM群组）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 群组标识 | IM_GROUP_ID | variableCharacters | 100 | 0 | 是 | 否 |
| IM群主标识 | IM_GROUP_OWNER_ID | number | 19 | 0 | 否 | 是 |
| IM用户偏好设置 | IM_USER_PREFERENCE_ID | number | 19 | 0 | 否 | 是 |
| 群组名称 | IM_GROUP_NAME | variableCharacters | 128 |  | 否 | 否 |
| 群组描述 | IM_GROUP_DESC | variableCharacters | 512 |  | 否 | 是 |
| 群公开标志 | PUBLIC_FLAG | flagType | 19 | 0 | 否 | 是 |
| 入群审批标志 | JOIN_GROUP_APPROVED_FLAG | flagType | 19 | 0 | 否 | 是 |
| 邀请入群标志 | INVITED_FLAG | flagType | 19 | 0 | 否 | 是 |
| 群成员上限 | MAX_USERS | integer |  |  | 否 | 是 |
| 现有成员总数 | MEMBER_COUNT | integer |  |  | 否 | 是 |
| 邀请加群，被邀请人是否需要确认 | JOIN_USER_INVITE_FLAG | flagType | 19 | 0 | 否 | 是 |
| 群组扩展信息 | IM_GROUP_EXT | variableCharacters | 1024 |  | 否 | 是 |
| 是否全员禁言 | MUTED_FLAG | flagType | 19 | 0 | 否 | 是 |
| 组织标识 | ORG_ID | number | 19 | 0 | 否 | 是 |
| 集团标识 | GROUP_ORG_ID | number | 19 | 0 | 否 | 是 |
| 头像校验码 | AVATAR_SIGN | variableCharacters | 255 |  | 否 | 是 |
| 头像路径 | AVATAR_URL | variableCharacters | 1024 |  | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建人账号 | CREATED_BY | number | 19 | 0 | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 最后修改人账号 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |

---

## IM_GROUP_MEMBER（IM群组成员）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| IM群组成员标识 | IM_GROUP_MEMBER_ID | number | 19 | 0 | 是 | 否 |
| IM群组标识 | IM_GROUP_ID | variableCharacters | 100 | 0 | 否 | 否 |
| IM用户标识 | IM_USER_ID | variableCharacters | 100 |  | 否 | 否 |
| IM群成员类型 | IM_USER_TYPE_CODE | number | 19 | 0 | 否 | 否 |
| 黑名单标志 | BLOCK_FLAG | flagType | 19 | 0 | 否 | 是 |
| 禁言标志 | MUTED_FLAG | flagType | 19 | 0 | 否 | 是 |
| 集团标识 | GROUP_ORG_ID | number | 19 | 0 | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建人账号 | CREATED_BY | number | 19 | 0 | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 最后修改人账号 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |

---

## IM_USER（IM用户）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| IM用户标识 | IM_USER_ID | variableCharacters | 100 |  | 是 | 否 |
| IM用户偏好设置标识 | IM_USER_PREFERENCE_ID | number | 19 | 0 | 否 | 是 |
| 账户标识 | ACCOUNT_ID | number | 19 | 0 | 否 | 否 |
| 集团标识 | GROUP_ORG_ID | number | 19 | 0 | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建人账号 | CREATED_BY | number | 19 | 0 | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 最后修改人账号 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |

---

## IM_USER_PREFERENCE（IM用户偏好设置）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| IM用户偏好设置 | IM_USER_PREFERENCE_ID | number | 19 | 0 | 是 | 否 |
| IM偏好关联类型 | RELATION_TYPE_CODE | number | 19 | 0 | 否 | 否 |
| IM偏好项属性类型 | ATTR_TYPE_CODE | number | 19 | 0 | 否 | 否 |
| IM偏好项属性值 | ATTR_VALUE | variableCharacters | 255 |  | 否 | 否 |
| 集团标识 | GROUP_ORG_ID | number | 19 | 0 | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 否 |
| 创建人账号 | CREATED_BY | number | 19 | 0 | 否 | 否 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 否 |
| 最后修改人账号 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |

---

## M_INSPECTION（移动查房）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 移动查房记录标识 | M_INSPECTION_ID | number | 19 | 0 | 是 | 否 |
| 就诊标识 | ENCOUNTER_ID | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 是 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 是 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 是 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |

---

## M_INSPECTION_DETAIL（移动查房详情）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 移动查房详情标识 | M_INSPECTION_DETAIL_ID | number | 19 | 0 | 是 | 否 |
| 移动查房详情编码 | M_INSPECTION_DETAIL_NO | variableCharacters | 64 | 0 | 否 | 是 |
| 移动查房标识 | M_INSPECTION_ID | number | 19 | 0 | 否 | 是 |
| 移动查房详情类型代码 | M_INSPECTION_DETAIL_TYPE_CODE | number | 19 | 0 | 否 | 是 |
| 移动查房详情链接 | M_INSPECTION_DETAIL_URL | variableCharacters | 64 |  | 否 | 是 |
| 移动查房语音转文字 | M_VOICE_TO_TEXT | variableMultibyte | 256 |  | 否 | 是 |
| 移动查房录音创建时间 | M_RECORD_CREATED_AT | dateTime |  |  | 否 | 是 |
| 移动查房录音时长 | M_RECORD_DURATION | number | 19 | 0 | 否 | 是 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 是 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 是 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |

---

## M_INSPECTION_SYMPTOM（移动查房症状记录）


| 属性中文名 | 属性英文名 | 字段类型 | 字段长度 | 字段精度 | 主键 | 可空 |
| --- | --- | --- | --- | --- | --- | --- |
| 移动查房症状记录标识 | M_INSPECTION_SYMPTOM_ID | number | 19 | 0 | 是 | 否 |
| 就诊标识 | ENCOUNTER_ID | number | 19 | 0 | 否 | 否 |
| 症状数据来源代码 | SYMPTOM_DATA_SOURCE_CODE | number | 19 | 0 | 否 | 是 |
| 症状标识 | SYMPTOM_ID | number | 19 | 0 | 否 | 是 |
| 症状等级代码 | SYMPTOM_LEVEL_CODE | number | 19 | 0 | 否 | 是 |
| 症状等级已选择标志 | SYMPTOM_LEVEL_ASSIGNED_FLAG | number | 19 | 0 | 否 | 否 |
| 医院SOID | HOSPITAL_SOID | number | 19 | 0 | 否 | 否 |
| 逻辑删除 | IS_DEL | shortInteger |  |  | 否 | 是 |
| 创建日期时间 | CREATED_AT | dateTime |  |  | 否 | 是 |
| 创建人员标识 | CREATED_BY | number | 19 | 0 | 否 | 是 |
| 最后修改日期时间 | MODIFIED_AT | dateTime |  |  | 否 | 是 |
| 最后修改人员标识 | MODIFIED_BY | number | 19 | 0 | 否 | 是 |
