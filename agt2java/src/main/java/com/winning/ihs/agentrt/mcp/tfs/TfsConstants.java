package com.winning.ihs.agentrt.mcp.tfs;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** TFS 2018 常量 — 对齐 opencode/tfs-mcp constants.ts */
public final class TfsConstants {

    public static final String DEFAULT_BASE_URL = "http://tfs2018-web.winning.com.cn:8080/tfs";
    public static final int REQUEST_TIMEOUT_MS = 45_000;
    public static final int MAX_QUERY_RESULTS = 500;

    private static final Map<String, CollectionInfo> COLLECTIONS = new LinkedHashMap<>();
    private static final Map<String, String> PROJECTS = new LinkedHashMap<>();
    private static final Map<String, String> PROJECT_TO_COLLECTION = new LinkedHashMap<>();

    static {
        putCollection("DefaultCollection", "默认集合");
        putCollection("WinCode", "WinCode集合");
        putCollection("WINNING-6.0", "主集合");
        putCollection("WN_Data_Platform", "数据平台集合");
        putCollection("WN_DataHis", "数据HIS集合");
        putCollection("WN_HIS", "HIS产品集合");
        putCollection("WN_PH-Platform", "公共卫生平台集合");
        putCollection("WN_Project", "项目管理集合");
        putCollection("WN_SX", "SX集合");
        putCollection("WN_CQ", "重庆研发中心");
        putCollection("WN_TECH", "技术平台集合");
        putCollection("QuickShare", "快享集合");
        putCollection("WN_TJ", "天津集合");
        putCollection("WN_PlanningCenter", "规划中心集合");
        putCollection("WN_ToolDept", "工具部门集合");

        putProject("OA4.0", "4150312b-3a53-4da7-a8a7-e2bfe7fd970f", "WINNING-6.0");
        putProject("win-cloud", "b46e3a4d-0b96-4d7b-aa4a-216121a1ef73", "WINNING-6.0");
        putProject("WiNEX-Copilot", "a3f67cbb-d375-4a58-a6c8-da448150c495", "WINNING-6.0");
        putProject("WiNEX-DCP", "f4e79b7d-13e6-4e47-9a17-570d72d4f6ef", "WINNING-6.0");
        putProject("WiNEX-Outpatient", "e17bb6a1-2677-4695-8202-c3c296bbd05c", "WINNING-6.0");
        putProject("WiNEX-General", "250f7599-5c8c-4e93-892c-71157224ae73", "WINNING-6.0");
        putProject("WiNEX-Inpatient", "9e4a971d-4027-4c9a-b55b-f0b74487afb5", "WINNING-6.0");
        putProject("WiNEX-Inpatient-2", "fa2bf9fc-fdc9-4167-ae72-feef8525e1f5", "WINNING-6.0");
        putProject("WiNEX-Emergency", "5f498025-58dd-4ba0-8137-3fc962e1acaf", "WINNING-6.0");
        putProject("WiNEX-Integration", "7c4d1061-6885-4c24-8096-1e1fc9795432", "WINNING-6.0");
        putProject("WiNEX-MiddlePlatform", "8ef8a81d-59bd-455e-a86c-2687ba9b6e03", "WINNING-6.0");
        putProject("WiNEX-Cloud", "d4361d76-6ff9-4fc3-851c-536d9305c40c", "WINNING-6.0");
        putProject("WiNEX-Management", "e92e726a-8dbe-4385-998f-58182a4ddb1c", "WINNING-6.0");
        putProject("WiNEX-CaseHistory", "739645d0-5770-4efc-98d3-33c98e749837", "WINNING-6.0");
        putProject("WiNEX-Triage", "af9ab1c7-72ef-42cf-91a3-ef771be43f5a", "WINNING-6.0");
        putProject("WiNEX-MDM", "aa8c3418-9ec5-4c9e-8209-e229aeda3cfa", "WINNING-6.0");
        putProject("WiNEX-Specialized", "8f70e3be-75e3-4969-a3fb-93481dc2c589", "WINNING-6.0");
        putProject("WiNEX-Taikang", "af798a82-646e-467a-8f90-8f3b2c9c39a4", "WINNING-6.0");
        putProject("WiNEX-HospitalAdministration", "6dcd7f28-99b5-4f43-8877-82230e999906", "WINNING-6.0");
        putProject("WiNEX-PatientInterests", "6a84d2a9-b5ce-44e5-bce0-171ad6cd96e1", "WINNING-6.0");
        putProject("WiNEX-BasicInfoService", "7dfa9b49-818c-4765-8aae-aec1304af4e9", "WINNING-6.0");
        putProject("WINEX-ConfigManage", "18eb3c40-2667-435f-80df-51ce43b24935", "WINNING-6.0");
        putProject("WiNEX-MY", "6cdb1969-bbbc-4ea2-818a-ae29389df42e", "WINNING-6.0");
        putProject("MiddlePlatform", "5c6e7482-f12f-418d-8994-bc5aeaea75a8", "WINNING-6.0");
        putProject("UED", "58e8e9b0-5975-48d2-af2d-2719222c7ff0", "WINNING-6.0");
        putProject("BIS60", "1d989ffb-59c3-487c-9d09-c0b6362d3a40", "WN_TECH");
        putProject("LIS60", "95ce4d88-d5cf-43dd-8c19-cfe57e51cc10", "WN_TECH");
        putProject("MIIS", "f596a6ab-558f-491c-8ce5-36f3d908c77f", "WN_TECH");
        putProject("PACS_Viewer", "6cc17d90-ab03-4223-82f3-17563f858bff", "WN_TECH");
        putProject("HDIS", "c7dabbab-5a27-4f8d-b7f3-241116ccb4fc", "WN_TECH");
        putProject("WiNEX_PACS", "08817ae4-e290-482b-9271-9a20d003409e", "WN_TECH");
        putProject("EAHis", "202b20c2-d536-491f-80cb-75fee0acc1ba", "WN_HIS");
        putProject("Framework", "76afaec7-fac6-404e-a758-1de96e5c7f72", "WN_HIS");
        putProject("CIS", "6330259e-25fe-40a8-949f-e75043742644", "WN_HIS");
        putProject("NIS", "77acde39-5acb-473d-8cfb-96c6ee4a555d", "WN_HIS");
        putProject("ICIS", "dc772203-102b-419e-ae52-caf345098648", "WN_HIS");
        putProject("EDIS", "7d239b65-9108-40b8-bd5e-3b8503d2d75c", "WN_HIS");
        putProject("CDSS", "fc3b14a2-400c-47a0-9135-c7c8b47e6832", "WN_HIS");
        putProject("HSP", "bb28f15d-b9b7-4dbf-b9e1-8a40f049a5e7", "WN_TJ");
        putProject("TJHIS", "68a2601e-2c44-4fea-832e-cf2d1ff20e39", "WN_TJ");
        putProject("EMR-CLOUD", "cbbd93ab-9b4d-4fd3-8d8e-fb9228441b03", "WN_TJ");
        putProject("CMS", "2c738a05-df11-4b3b-9f44-47d878181319", "WN_TJ");
        putProject("OA", "0bf92cec-e364-4585-93b5-5eeb12437d3f", "WN_TJ");
        putProject("HRMIS", "d24c2e9d-f75b-4573-a8a1-cc2246fcaeb0", "WN_TJ");
        putProject("CIS-CLOUD", "847250f9-15bf-43eb-9fe0-7c58f12445ed", "WN_TJ");
        putProject("PEIS", "28892122-8875-405a-bd44-bac7c6aab06d", "WN_TJ");
        putProject("API-OTHERS", "d03ff304-9b53-4b5f-9160-0786dbba34e9", "WN_TJ");
        putProject("API-WINNING", "5a58f19e-93fc-432c-ae1d-87be90cc51a3", "WN_TJ");
    }

    public record CollectionInfo(String name, String url, String description) {}

    private TfsConstants() {
    }

    private static void putCollection(String name, String description) {
        COLLECTIONS.put(name, new CollectionInfo(name, DEFAULT_BASE_URL + "/" + name, description));
    }

    private static void putProject(String name, String id, String collection) {
        PROJECTS.put(name, id);
        PROJECT_TO_COLLECTION.put(name, collection);
    }

    public static Map<String, CollectionInfo> collections() {
        return Map.copyOf(COLLECTIONS);
    }

    public static CollectionInfo collection(String name) {
        return COLLECTIONS.get(name);
    }

    public static String collectionUrl(String name, String baseUrl) {
        CollectionInfo info = COLLECTIONS.get(name);
        if (info != null) {
            return info.url();
        }
        String base = baseUrl.replaceAll("/+$", "");
        return base + "/" + name;
    }

    public static Map<String, String> projects() {
        return Map.copyOf(PROJECTS);
    }

    public static String projectCollection(String project) {
        return PROJECT_TO_COLLECTION.getOrDefault(project, "WINNING-6.0");
    }

    public static final Map<String, String> WORK_ITEM_TYPE_MAP = Map.ofEntries(
            Map.entry("Task", "任务"),
            Map.entry("User Story", "需求"),
            Map.entry("Feature", "特性"),
            Map.entry("Epic", "长篇故事"),
            Map.entry("Test Case", "测试用例"),
            Map.entry("Bug", "Bug")
    );

    public static final Map<String, String> STATE_MAP = Map.ofEntries(
            Map.entry("Active", "活动"),
            Map.entry("Resolved", "已解决"),
            Map.entry("Closed", "已关闭"),
            Map.entry("Proposed", "已建议"),
            Map.entry("New", "新建"),
            Map.entry("In Progress", "进行中")
    );

    public static List<String> defaultQueryFields() {
        return List.of("System.Id", "System.Title", "System.State", "System.WorkItemType");
    }
}
