"""Run acceptance scenarios against a LOCAL synthetic API; write actual observations.

This deliberately creates demo cases. Use a throwaway local server only.
"""
import argparse
import csv
import json
import sys
import uuid
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import urlsplit
from urllib.request import Request, urlopen


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", default="http://localhost:8080")
    parser.add_argument("--out", default="docs/uat_results.csv")
    args = parser.parse_args()
    base = args.base.rstrip("/")
    if urlsplit(base).hostname not in ("localhost", "127.0.0.1", "::1"):
        parser.error("Use a throwaway local synthetic server, never a production system.")
    run = uuid.uuid4().hex[:8]
    results = []

    def request(path, data=None):
        req = Request(base + path, data=None if data is None else json.dumps(data).encode(),
                      headers={"Content-Type": "application/json"})
        try:
            with urlopen(req, timeout=10) as response:
                return response.status, json.load(response)
        except HTTPError as error:
            return error.code, json.loads(error.read())
    def submit(ref, **updates):
        payload = dict(applicantRef=f"UAT-{run}-{ref}", productType="TERM_LIFE",
                       sumAssured=100000, age=30, smoker=False, bmi=22.0,
                       occupationClass=1, priorClaims=False, countryRisk="LOW",
                       pep=False, docsComplete=True, actor="uat.intake")
        payload.update(updates)
        return request("/cases", payload)
    def verify(test, requirement, expectation, scenario):
        try:
            passed, observed = scenario()
        except Exception as error:
            passed, observed = False, f"{type(error).__name__}: {error}"
        results.append((test, requirement, expectation, observed, "PASS" if passed else "FAIL"))
        print(f"{test}: {'PASS' if passed else 'FAIL'} — {observed}")

    def low():
        status, data = submit("LOW")
        return status == 201 and data.get("route") == "FAST_TRACK" and data.get("slaStatus") == "ON_TRACK", f"HTTP {status}; route={data.get('route')}; SLA={data.get('slaStatus')}"
    def incomplete():
        status, data = submit("DOCS", docsComplete=False)
        ident = data["id"]
        s2, ready = request(f"/cases/{ident}/documents", {"actor":"uat.ops"})
        ok = status == 201 and data["status"] == "AWAITING_DOCUMENTS" and data.get("dueAt") is None and data["slaStatus"] == "PAUSED" and s2 == 200 and ready["dueAt"] is not None and ready["status"] == "TRIAGED"
        return ok, f"HTTP {status}; {data['status']}/{data['slaStatus']}, due={data.get('dueAt')}; documents HTTP {s2}; {ready['status']}/{ready['slaStatus']}, due set={ready['dueAt'] is not None}"
    def senior():
        status, data = submit("PEP", pep=True)
        ident = data["id"]
        s2, _ = request(f"/cases/{ident}/assign", {"assignee":"uat.junior","authority":"JUNIOR"})
        s3, _ = request(f"/cases/{ident}/override", {"actor":"uat.senior","route":"STANDARD","reason":"Review completed"})
        return status == 201 and data["route"] == "SENIOR_REVIEW" and data["forcedSeniorReview"] and s2 == 409 and s3 == 409, f"HTTP {status}; {data['route']}; junior assignment HTTP {s2}; downgrade HTTP {s3}"
    def invalid():
        status, data = request("/cases", {"applicantRef":"INVALID"})
        errors = data.get("errors", [])
        return status == 400 and "docsComplete is required" in errors, f"HTTP {status}; docsComplete required={('docsComplete is required' in errors)}; {len(errors)} validation errors"
    def decision():
        status, data = submit("DECIDE")
        ident = data["id"]
        s2, _ = request(f"/cases/{ident}/decision", {"actor":"uat.junior","decision":"APPROVE"})
        s3, _ = request(f"/cases/{ident}/assign", {"assignee":"uat.junior","authority":"JUNIOR"})
        s4, _ = request(f"/cases/{ident}/decision", {"actor":"uat.junior","decision":"DECLINE","reason":""})
        s5, done = request(f"/cases/{ident}/decision", {"actor":"uat.junior","decision":"APPROVE"})
        audit = [x["action"] for x in done["audit"]]
        ok = (status, s2, s3, s4, s5) == (201,409,200,400,200) and done["status"] == "DECIDED" and done["slaStatus"] == "MET" and audit == ["SUBMITTED","TRIAGED","ASSIGNED","DECISION"]
        return ok, f"submit {status}; unassigned decision {s2}; assign {s3}; decline without reason {s4}; approve {s5}; {done['status']}/{done['slaStatus']}; audit={','.join(audit)}"

    verify("UAT-01", "BR-01: route complete low-risk case", "201, FAST_TRACK, ON_TRACK", low)
    verify("UAT-02", "BR-02: hold SLA until documents complete", "201, PAUSED/null due; 200 TRIAGED with due date", incomplete)
    verify("UAT-03", "BR-03: enforce hard senior-review rules", "201 SENIOR_REVIEW; junior assignment and downgrade return 409", senior)
    verify("UAT-04", "BR-04: reject incomplete input", "400 with docsComplete required error", invalid)
    verify("UAT-05", "BR-05: controlled decision and audit", "409 before assignment, 400 missing decline reason, 200 approved; four audit events, MET", decision)
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    with out.open("w", newline="", encoding="utf-8") as handle:
        writer = csv.writer(handle, lineterminator="\n")
        writer.writerow(["ID","Requirement","Expected result","Actual result","Status"])
        writer.writerows(results)
    passed = sum(r[-1] == "PASS" for r in results)
    print(f"{passed}/{len(results)} passed; actual observations saved to {out}")
    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())
