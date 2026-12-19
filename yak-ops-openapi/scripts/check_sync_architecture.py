"""Run from any directory with Python 3.10+. No database or frontend runtime required."""
import json
import re
from pathlib import Path

from generate_sync_types import MODULE, OUTPUT, SPEC, generate

ROOT = MODULE.parent
TASK = ROOT / "yak-ops-task-plugin/yak-ops-task-data-sync/src/main/java/io/yak/ops/plugin/task/datasync"
API = ROOT / "yak-ops-api/src/main/java/io/yak/ops/api/service/impl/DataSyncDefinitionServiceImpl.java"


def read(path):
    return path.read_text(encoding="utf-8")


def check(condition, message):
    if not condition:
        raise SystemExit(message)


def check_models(schemas):
    source = read(TASK / "definition/SyncDefinition.java")
    intent = schemas["SyncIntent"]["properties"]
    table = schemas["SyncTable"]["properties"]
    execution = intent["execution"]["properties"]
    models = {
        "Intent": intent,
        "Endpoint": schemas["SyncEndpoint"]["properties"],
        "Table": table,
        "TableRef": table["source"]["properties"],
        "Column": table["columns"]["items"]["properties"],
        "SchemaPolicy": intent["schema"]["properties"],
        "Execution": execution,
        "Settings": execution["settings"]["properties"],
    }
    for name, properties in models.items():
        body = source.split("class " + name + " {", 1)[1].split("\n    }", 1)[0]
        fields = set(re.findall(r"private final [^;\n]+ (\w+);", body))
        for wire, field in re.findall(r'@JsonProperty\("([^"]+)"\)\s+\S+\s+(\w+)', body):
            if field in fields:
                fields.remove(field)
                fields.add(wire)
        check(fields == set(properties), f"SyncDefinition.{name} drift: {fields ^ set(properties)}")
    for name, field in (("Scope", schemas["SyncDefinition"]["properties"]["scope"]),
                        ("Mode", intent["mode"]), ("Strategy", intent["strategy"])):
        body = source.split("enum " + name, 1)[1].split("}", 1)[0]
        check(set(re.findall(r"[A-Z_]+", body)) == set(field["enum"]), name + " drift")
    types = read(TASK / "connector/ConnectorOptionType.java").split("enum ConnectorOptionType", 1)[1]
    check(set(re.findall(r"[A-Z_]+", types)) == set(schemas["SyncOptionType"]["enum"]), "Option type drift")
    validator = read(TASK / "pipeline/PipelineValidator.java")
    cdc = ROOT / "yak-ops-cdc/yak-ops-cdc-common/src/main/java/org/apache/flink/cdc/common"
    tags = dict(re.findall(r'^\s+([A-Z_]+)\("([^"]+)"\)', read(cdc / "event/SchemaChangeEventType.java"), re.M))
    behaviors = validator.split("SCHEMA_CHANGE_BEHAVIORS =", 1)[1].split(";", 1)[0]
    events = validator.split("SCHEMA_CHANGE_EVENTS =", 1)[1].split(";", 1)[0]
    check({name.lower() for name in re.findall(r"SchemaChangeBehavior\.([A-Z_]+)", behaviors)}
          == set(schemas["SyncSchemaBehavior"]["enum"]), "SchemaChangeBehavior drift")
    check({tags[name] for name in re.findall(r"SchemaChangeEventType\.([A-Z_]+)", events)}
          == set(schemas["SyncSchemaEvent"]["enum"]), "SchemaChangeEventType drift")
    defaults = read(TASK / "pipeline/SyncDefaults.java").split("return Map.of(", 1)[1].split(");", 1)[0]
    check(set(re.findall(r'"(\w+)"', defaults)) == set(schemas["SyncEngineDefaults"]["properties"]),
          "SyncDefaults and OpenAPI disagree")


def check_api(spec):
    api = API.parents[2]
    schemas = spec["components"]["schemas"]
    base = "/projects/{projectCode}/data-sync"
    controller = read(api / "controller/DataSyncController.java")
    for method, route in re.findall(r'@(Get|Post|Put|Delete)Mapping\("([^"]+)"\)', controller):
        check(method.lower() in spec["paths"].get(base + route, {}), f"Missing {method} {route}")
    for route in ("/tasks", "/instances"):
        params = spec["paths"][base + route]["get"]["parameters"]
        check(any(p["name"] == "syncType" and p["schema"].get("$ref") == "#/components/schemas/SyncExecutionType"
                  for p in params), f"Missing syncType filter on {route}")
    for path in ("dto/datasync/DataSyncTaskRequest", "dto/datasync/DataSyncInstanceActionRequest",
                 "vo/DataSyncTaskVO", "vo/DataSyncInstanceVO", "vo/DataSyncExecutionReportVO"):
        fields = set(re.findall(r"private \S+ (\w+);", read(api / (path + ".java"))))
        expected = set(schemas[Path(path).name]["properties"])
        check(fields == expected, f"{path} contract drift: {fields ^ expected}")
    common = ROOT / "yak-ops-common/src/main/java/io/yak/ops/common/enums"
    for path, name in ((api / "enums/DataSyncType.java", "SyncExecutionType"),
                       (api / "enums/DataSyncInstanceAction.java", "SyncInstanceAction"),
                       (common / "WarningType.java", "SyncWarningType")):
        names = re.findall(r"^    ([A-Z][A-Z_]+)(?=\(|,|;|\s*$)", read(path), re.M)
        check(set(names) == set(schemas[name]["enum"]), name + " drift")


def check_ownership():
    for path in (TASK / "connector").glob("*/*Provider.java"):
        code = read(path)
        check(not re.search(r"ConnectorOption\.builder\(|\.(type|min|max|required)\(", code),
              f"{path.name}: bind the factory option via catalog.expose")
        for stmt in code.split(";"):
            if ".defaultValue(" in stmt:
                check("ConnectorOption.custom(" in stmt and "ConfigOptions.key(" in stmt,
                      f"{path.name}: duplicate default")
        keys = re.findall(r'catalog\.expose\("([^"]+)"', code)
        check(len(keys) == len(set(keys)), f"{path.name}: duplicate exposed key")
    owners = {"SyncPlanner": "SyncCompiler.java", "PlanRenderer": "PipelineBuilder.java",
              "PipelineBuilder": "SyncCompiler.java"}
    for path in [*TASK.rglob("*.java"), API]:
        code = read(path)
        for symbol, owner in owners.items():
            if path.name != owner:
                check(not re.search(r"new\s+" + symbol + r"\s*\(", code),
                      f"{path.name}: {symbol} construction belongs to {owner}")
    check("compiler.compile(" in read(API) and "compiler.runtime(" in read(TASK / "execution/JobRunner.java"),
          "Route the API and worker through SyncCompiler")


if __name__ == "__main__":
    spec = json.loads(read(SPEC))
    check_models(spec["components"]["schemas"])
    check_api(spec)
    check_ownership()
    check(read(OUTPUT) == generate(), "Regenerate data-sync types with generate_sync_types.py")
    print("Data Sync contract and compiler ownership checks passed")
