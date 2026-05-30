# ontology_query.py
# SPARQL查询接口 - MDT会诊排期调度本体
# 用途: 通过SPARQL查询病种-科室映射关系，不再让LLM读懂OWL文件

import os
import rdflib
from rdflib import Graph, Namespace, URIRef, Literal, RDF, RDFS

MDT = Namespace("http://www.mdtai.org/ontology/scheduling#")
CORE = Namespace("http://www.mdtai.org/ontology/core#")
HC = Namespace("http://www.mdtai.org/ontology/healthcare-core#")

ONTOLOGY_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "..", "ont")
OWL_FILE = os.path.join(ONTOLOGY_DIR, "layer3-applications", "03-scheduling", "MDT_Scheduling.owl")


def _dept_name(uri) -> str:
    """从科室URI中提取名称"""
    uri_str = str(uri)
    if "#Dept_" in uri_str:
        return uri_str.split("#Dept_")[-1]
    if "#" in uri_str:
        return uri_str.split("#")[-1]
    return uri_str


class OntologyQuery:
    """MDT排期调度本体查询接口"""
    
    def __init__(self, owl_path: str = None):
        self.owl_path = owl_path or OWL_FILE
        self.graph = Graph()
        self.graph.parse(self.owl_path, format="xml")
        self.graph.bind("mdt", MDT)
        self.graph.bind("core", CORE)
        self.graph.bind("hc", HC)
    
    def _parse_dept_uri(self, uri) -> dict:
        """解析科室URI，返回结构化数据"""
        uri_str = str(uri)
        name = _dept_name(uri)
        return {"dept_id": uri_str, "name": name}
    
    def get_disease_departments(self, disease_name: str) -> dict:
        """
        查询病种对应的科室组合（核心+推荐+可选）
        
        Returns:
            {
                "disease_code": "SCLC_MDT_001",
                "disease_name": "小细胞肺癌",
                "core_depts": [{"dept_id": "...", "name": "肿瘤内科", "type": "core"}, ...],
                "recommended_depts": [...],
                "optional_depts": [...]
            }
        """
        query = f"""
        PREFIX mdt: <http://www.mdtai.org/ontology/scheduling#>
        PREFIX rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#>
        PREFIX rdfs: <http://www.w3.org/2000/01/rdf-schema#>
        
        SELECT ?rule ?disease_code
               (GROUP_CONCAT(DISTINCT ?core; SEPARATOR="|") AS ?core_depts)
               (GROUP_CONCAT(DISTINCT ?rec; SEPARATOR="|") AS ?recommended_depts)
               (GROUP_CONCAT(DISTINCT ?opt; SEPARATOR="|") AS ?optional_depts)
        WHERE {{
          ?rule rdf:type mdt:DiseaseSchedulingRule .
          ?rule mdt:diseaseName ?disease_name .
          FILTER(?disease_name = "{disease_name}")
          OPTIONAL {{ ?rule mdt:diseaseCode ?disease_code . }}
          OPTIONAL {{ ?rule mdt:hasCoreDept ?core . }}
          OPTIONAL {{ ?rule mdt:hasRecommendedDept ?rec . }}
          OPTIONAL {{ ?rule mdt:hasOptionalDept ?opt . }}
        }}
        GROUP BY ?rule ?disease_code
        """
        
        result = list(self.graph.query(query))
        if not result:
            return None
        
        row = result[0]
        disease_code = str(row.disease_code) if row.disease_code else ""
        
        def parse_depts(dept_str, dept_type):
            if not dept_str or dept_str == "":
                return []
            return [self._parse_dept_uri(d.strip()) | {"type": dept_type} 
                    for d in str(dept_str).split("|") if d.strip()]
        
        return {
            "disease_code": disease_code,
            "disease_name": disease_name,
            "core_depts": parse_depts(row.core_depts, "core"),
            "recommended_depts": parse_depts(row.recommended_depts, "recommended"),
            "optional_depts": parse_depts(row.optional_depts, "optional")
        }
    
    def list_all_diseases(self) -> list:
        """查询所有有病种规则实例的病种"""
        query = """
        PREFIX mdt: <http://www.mdtai.org/ontology/scheduling#>
        PREFIX rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#>
        
        SELECT DISTINCT ?disease_name ?disease_code
        WHERE {
          ?rule rdf:type mdt:DiseaseSchedulingRule .
          ?rule mdt:diseaseName ?disease_name .
          OPTIONAL { ?rule mdt:diseaseCode ?disease_code . }
        }
        ORDER BY ?disease_name
        """
        return [{"disease_name": str(r.disease_name), "disease_code": str(r.disease_code) if r.disease_code else ""}
                for r in self.graph.query(query)]
    
    def get_schedule_status_enum(self) -> list:
        """查询排期状态的枚举值"""
        query = "PREFIX mdt: <http://www.mdtai.org/ontology/scheduling#> SELECT ?s WHERE { ?s rdf:type mdt:ScheduleStatus . }"
        return [str(r.s).split("#")[-1] for r in self.graph.query(query)]
    
    def get_adjustment_options(self) -> list:
        """查询排期调整选项枚举"""
        query = """
        PREFIX mdt: <http://www.mdtai.org/ontology/scheduling#>
        PREFIX rdfs: <http://www.w3.org/2000/01/rdf-schema#>
        SELECT ?opt (SAMPLE(?lbl) AS ?label)
        WHERE { ?opt rdf:type mdt:AdjustmentOption ; rdfs:label ?lbl . FILTER(LANG(?lbl)=\"\" || LANG(?lbl)=\"zh\") }
        GROUP BY ?opt
        """
        return [{"id": str(r.opt).split("#")[-1], "label": str(r.label)} for r in self.graph.query(query)]
    
    def get_expert_unavailable_reasons(self) -> list:
        """查询专家不可用原因枚举"""
        query = """
        PREFIX mdt: <http://www.mdtai.org/ontology/scheduling#>
        PREFIX rdfs: <http://www.w3.org/2000/01/rdf-schema#>
        SELECT ?r (SAMPLE(?lbl) AS ?label)
        WHERE { ?r rdf:type mdt:UnavailableReason ; rdfs:label ?lbl . FILTER(LANG(?lbl)=\"\" || LANG(?lbl)=\"zh\") }
        GROUP BY ?r
        """
        return [{"id": str(r.r).split("#")[-1], "label": str(r.label)} for r in self.graph.query(query)]
    
    def get_dept_priority_levels(self) -> list:
        """查询科室优先级枚举"""
        query = "PREFIX mdt: <http://www.mdtai.org/ontology/scheduling#> SELECT ?l WHERE { ?l rdf:type mdt:DeptPriority . }"
        return [str(r.l).split("#")[-1] for r in self.graph.query(query)]
    
    def get_fixed_team_info(self, team_id: str) -> dict:
        """
        查询固定团队的详细信息
        
        Args:
            team_id: 团队ID片段，如"CARDIO"或完整的"TEAM_CARDIO_001"
            
        Returns:
            {"team_id": "...", "team_name": "...", "depts": [...], "experts": [...]}
        """
        # 先找到团队个体
        query = f"""
        PREFIX mdt: <http://www.mdtai.org/ontology/scheduling#>
        PREFIX rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#>
        PREFIX rdfs: <http://www.w3.org/2000/01/rdf-schema#>
        
        SELECT ?team ?team_name
        WHERE {{
          ?team rdf:type mdt:TeamSchedule .
          ?team rdfs:label ?team_name .
          FILTER(STR(?team) = "http://www.mdtai.org/ontology/scheduling#TEAM_{team_id}")
        }}
        """
        
        result = list(self.graph.query(query))
        if not result:
            return None
        
        row = result[0]
        team_uri = str(row.team).split("#")[-1]
        
        # 查询团队科室
        depts_query = f"""
        PREFIX mdt: <http://www.mdtai.org/ontology/scheduling#>
        SELECT ?dept WHERE {{
          mdt:{team_uri} mdt:hasTeamDept ?dept .
        }}
        """
        depts = [_dept_name(r.dept) for r in self.graph.query(depts_query)]
        
        # 查询团队专家
        experts_query = f"""
        PREFIX mdt: <http://www.mdtai.org/ontology/scheduling#>
        SELECT ?exp_id ?exp_name ?exp_dept WHERE {{
          mdt:{team_uri} mdt:hasTeamExpert ?exp .
          ?exp mdt:expertId ?exp_id .
          ?exp mdt:expertName ?exp_name .
          ?exp mdt:expertDept ?exp_dept .
        }}
        """
        experts = [{"expert_id": str(r.exp_id), "expert_name": str(r.exp_name), "dept": str(r.exp_dept)}
                    for r in self.graph.query(experts_query)]
        
        return {
            "team_id": team_uri,
            "team_name": str(row.team_name),
            "depts": depts,
            "experts": experts
        }
    
    def raw_sparql(self, query: str) -> list:
        """执行自定义SPARQL查询（供高级使用）"""
        return list(self.graph.query(query))


def quick_get_departments(disease_name: str) -> dict:
    """快速查询病种科室组合"""
    oq = OntologyQuery()
    return oq.get_disease_departments(disease_name)


if __name__ == "__main__":
    oq = OntologyQuery()
    print("=== all diseases ===")
    for d in oq.list_all_diseases():
        print("  ", d["disease_name"], "(" + d["disease_code"] + ")")
    r = oq.get_disease_departments("小细胞肺癌")
    if r:
        print("core:", [d["name"] for d in r["core_depts"]])
        print("rec:", [d["name"] for d in r["recommended_depts"]])
        print("opt:", [d["name"] for d in r["optional_depts"]])
    t = oq.get_fixed_team_info("CARDIO_001")
    print("CARDIO team:", t)
