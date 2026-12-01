"""Vérifie le connecteur avec les comptes publics de démonstration."""

import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "app/src/main/python"))
from school_connector import run


def call(action, **payload):
    return json.loads(run(action, json.dumps(payload)))


def success(action, **payload):
    result = call(action, **payload)
    if "error" in result:
        raise RuntimeError(f"{action}: {result['error']}")
    return result


def check():
    learners = success("demo", role="parent")["profiles"]
    assert len({learner["id"] for learner in learners}) >= 2
    first, second = learners[:2]
    original = success("grades", child_id=first["id"])
    success("grades", child_id=second["id"])
    assert success("grades", child_id=first["id"]) == original
    for learner in (first, second):
        lesson_count = len(success("schedule", child_id=learner["id"])["items"])
        work_count = len(success("homework", child_id=learner["id"])["items"])
        print(f"Parent, classe {learner['group']} : {lesson_count} cours, {work_count} devoirs.")
    if original["periods"]:
        period = original["periods"][0]
        assert success("grades", child_id=first["id"], period_id=period["id"])["period_id"] == period["id"]
    assert call("grades", child_id="invalid") == {"error": "child"}
    success("disconnect")
    assert call("grades", child_id=first["id"]) == {"error": "expired"}

    demo = success("demo", role="student")["profiles"]
    assert len(demo) == 1
    student = success(
        "direct",
        role="student",
        url="https://demo.index-education.net/pronote/",
        username="demonstration",
        password="pronotevs",
    )["profiles"]
    assert len(student) == 1
    for field in ("name", "group", "school"):
        assert student[0][field] == demo[0][field]
    grades = success("grades", child_id=student[0]["id"])
    print(f"Élève : {len(grades['items'])} notes sur la période sélectionnée.")

    assert call("direct", role="parent", url="https://demo.index-education.net/pronote/eleve.html") == {"error": "wrong_role"}
    assert call("direct", role="parent", url="http://demo.index-education.net/pronote/") == {"error": "url"}
    qr = json.dumps({"url": "https://demo.index-education.net/pronote/mobile.parent.html"})
    assert call("qr", role="parent", pin="1234", qr=qr) == {"error": "qr"}


if __name__ == "__main__":
    try:
        check()
    finally:
        success("disconnect")
