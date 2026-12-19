"""Verify request metadata against local copies of the published Binance OpenAPI schemas.

The package itself has no Python or network dependency. Only maintainers refreshing the
snapshot need PyYAML. Never execute embedded examples or resolve remote references.
"""
from collections import Counter
import csv
import hashlib
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
SURFACES = {"rest-api": "REST", "ws-api": "RPC", "ws-streams": "STREAM"}
MIMES = {"": "QUERY", "application/json": "JSON", "application/x-www-form-urlencoded": "FORM"}
SMALL_INTS = set(
    "limit page pageNo pageSize pageIndex pageNumber size rows current levels depth leverage "
    "window intervalNum positionLimit periodDays quoteQtyPrecision precision year month".split()
)


def resolve(spec, value):
    """Expand only local JSON pointers to components needed for parameter inspection."""
    if "$ref" not in value:
        return value
    ref = value["$ref"]
    if not ref.startswith("#/"):
        raise ValueError("Expected a local reference")
    for step in ref[2:].split("/"):
        spec = spec[step.replace("~1", "/").replace("~0", "~")]
    return spec


def properties(spec, operation, surface):
    body = resolve(spec, operation.get("requestBody", {}))
    content = body.get("content", {})
    mime = next(iter(content), "")
    schema = resolve(spec, content.get(mime, {}).get("schema", {}))
    if surface == "RPC":
        schema = resolve(spec, schema["properties"].get("params", {}))
    fields = []
    for param in operation.get("parameters", []):
        param = resolve(spec, param)
        name, location = param["name"], param["in"]
        if surface == "STREAM" and location != "path":
            continue
        if location == "header" and name != "lang":
            continue
        fields.append((name, resolve(spec, param["schema"]), param.get("required", False), location))
    if surface != "STREAM":
        for name, field in schema.get("properties", {}).items():
            fields.append((name, resolve(spec, field), name in schema.get("required", []), "body"))
    return MIMES[mime], fields


def kotlin_type(surface, name, prop):
    if surface == "STREAM":
        if name == "listenKey":
            return "ListenKey"
        return "Int" if name in ("levels", "level") else "String"
    if prop["type"] == "integer":
        return "Int" if name in SMALL_INTS or prop.get("format") == "int32" else "Long"
    return dict(string="String", number="Decimal", boolean="Boolean",
                array="JsonArray", object="JsonObject")[prop["type"]]


def security(spec, service, surface, route, op, names):
    if surface == "STREAM":
        if service == "Prediction":
            return "SAPI_STREAM"
        return "LISTEN_KEY" if "listenKey" in names else "PUBLIC"
    if service == "Kyc":
        return "KYC"
    if service == "Oms" and route.startswith("/v1/api-key/"):
        return "OAUTH"
    if op.get("x-signed"):
        return "SIGNED"
    if surface == "RPC":
        if route == "userDataStream.subscribe":
            return "SESSION"
        return "API_KEY" if "apiKey" in names else "PUBLIC"
    if any(resolve(spec, f)["name"] == "X-MBX-APIKEY" for f in op.get("parameters", [])):
        return "TIMED_KEY" if "timestamp" in names else "API_KEY"
    return "PUBLIC"


def describe(spec, service):
    """Retain protocol facts only. Documentation, examples and schemas remain upstream."""
    surface = SURFACES[spec["x-product-type"]]
    for path, methods in spec["paths"].items():
        for method, op in methods.items():
            if method not in ("get", "post", "put", "delete"):
                continue
            route = path if surface == "REST" else path.removeprefix("/")
            encoding, fields = properties(spec, op, surface)
            names = [name for name, *_ in fields]
            security_type = security(spec, service, surface, route, op, names)
            group = (op.get("tags") or ["Other"])[0]
            args, choices = [], []
            timing = "-"
            for name, prop, required, location in fields:
                if name == "timestamp":
                    timing = location[0] + ("W" if "recvWindow" in names else "")
                    continue
                if name in ("recvWindow", "signature"):
                    continue
                if name == "apiKey" and surface == "RPC":
                    continue
                if name == "bizEntityKey" and service == "Kyc":
                    continue
                kind = kotlin_type(surface, name, prop)
                suffix = "" if required else "?"
                args.append(f"{location[0]}.{name}:{kind}{suffix}")
                if prop.get("enum"):
                    allowed = ",".join(str(item) for item in prop["enum"])
                    choices.append(f"{name}={allowed}")
            yield {
                "product": service, "surface": surface, "id": op["operationId"],
                "verb": method.upper() if surface == "REST" else "-", "route": route,
                "group": group, "auth": security_type, "timing": timing,
                "encoding": encoding if surface == "REST" else "-",
                "fields": " ".join(args) or "-", "choices": " ".join(choices) or "-",
            }


def rows(name):
    with (ROOT / "catalog" / name).open(encoding="utf-8", newline="") as file:
        return list(csv.DictReader(file, delimiter="\t"))


def key(row):
    return row["product"], row["surface"], row["id"]


def main(folder):
    import yaml

    files = {hashlib.sha256(p.read_bytes()).hexdigest(): p for p in folder.glob("*.yaml")}
    expected = {key(row): row for row in rows("operations.tsv")}
    actual = {}
    counts = Counter()
    for source in rows("sources.tsv"):
        path = files.get(source["sha256"])
        if not path:
            raise SystemExit(f"Missing or revised schema for {source['product']} {source['surface']}")
        spec = yaml.safe_load(path.read_bytes())
        records = list(describe(spec, source["product"]))
        if len(records) != int(source["count"]):
            raise SystemExit(f"Operation count mismatch in {path.name}")
        for row in records:
            identity = key(row)
            if identity in actual or row["surface"] != source["surface"]:
                raise SystemExit(f"Invalid operation identity {identity}")
            actual[identity] = row
            counts[row["surface"]] += 1
            for field, value in row.items():
                if expected.get(identity, {}).get(field) != value:
                    raise SystemExit(f"{identity} has changed field {field}")
    if actual.keys() != expected.keys():
        raise SystemExit("Local bindings differ from the upstream catalogue")
    print(f"Verified {len(actual)} operations against pinned source files: {dict(counts)}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("Usage: python3 tools/verify_binance_schemas.py SCHEMA_DIRECTORY")
    main(Path(sys.argv[1]))
