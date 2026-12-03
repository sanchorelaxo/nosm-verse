#!/usr/bin/env python3
"""Load the Ariadne test maps into a running authoring server.

The maps are defined in this file, so the script is the source of truth for
reloading them after a store wipe or a fresh database.

    ./scripts/load-test-maps.py                 # add the maps that are missing
    ./scripts/load-test-maps.py --clear         # delete the test maps first
    ./scripts/load-test-maps.py --clear --current scene-swap-test
    ./scripts/load-test-maps.py --list          # show what the server holds

--clear deletes only the slugs listed here, matched with an $in filter on the
slug field. It never runs a filter on a field the documents may not carry.

Exit codes: 0 ok, 1 a load failed, 2 the server or the store was unreachable.
"""

import argparse
import json
import subprocess
import sys
import urllib.error
import urllib.request
from typing import Any

DEFAULT_BASE = "http://127.0.0.1:8080/ariadne/api/authoring"
DEFAULT_CONTAINER = "ariadne-mongo"
DB_NAME = "ariadne"

NCLEX_STEM = (
    "A nurse is caring for a 78-year-old male client who is 2 days post-operative "
    "from a total hip replacement. The client reports increased pain in his left "
    "calf, which is swollen and warm to the touch. Vital signs are: BP 150/90, "
    "HR 98, RR 20, Temp 99.8F (37.7C), O2 Sat 95% on room air.\n\n"
    "Which of the following actions should the nurse take FIRST?"
)

LOST_TEXT = "Text lost in the 2026-12-02 store wipe. Rewrite this step."

MAPS = [
    {
        "name": "NCLEX - Post-op Hip Replacement Calf Pain",
        "summary": ("Day 2 post-op total hip replacement: left calf pain, warmth and "
                    "swelling. Pick the first action and the best option."),
        "nodes": [
            ("stem", "Post-op calf pain", NCLEX_STEM, "START", 60, 40, []),
            ("a1", "1. PRN opioid", "Administer a PRN dose of opioid pain medication.",
             "MIDDLE", 60, 220, []),
            ("a2", "2. Elevate left leg", "Elevate the client's left leg on pillows.",
             "MIDDLE", 60, 340, []),
            ("a3", "3. Notify provider", "Notify the healthcare provider.",
             "MIDDLE", 60, 460, []),
            ("a4", "4. Doppler ultrasound", "Perform a Doppler ultrasound of the left leg.",
             "MIDDLE", 60, 580, []),
            ("a1a", "a) Morphine", "Give Morphine", "END", 420, 200, []),
            ("a1b", "b) Oxycodone", "Give Oxycodone", "END", 420, 260, []),
            ("a1c", "c) Hydromorphone", "Give Hydromorphone", "END", 420, 320, []),
            ("a2a", "a) both legs", "Elevate both legs", "END", 420, 390, []),
            ("a2b", "b) leg that hurts", "Elevate the leg that hurts", "END", 420, 450, []),
            ("a2c", "c) opposite leg", "Elevate the opposite leg", "END", 420, 510, []),
            ("a3a", "a) get them right away", "Call and get the provider right away",
             "END", 420, 580, []),
            ("a3b", "b) leave a message", "Leave a message for the provider",
             "END", 420, 640, []),
            ("a3c", "c) handle it alone", "Skip the call and handle it alone",
             "END", 420, 700, []),
            ("a4a", "a) doppler", "Doppler ultrasound", "END", 420, 770, []),
            ("a4b", "b) 3d scan", "3D scan", "END", 420, 830, []),
            ("a4c", "c) 4d scan", "4D scan", "END", 420, 890, []),
        ],
        "links": [
            ("stem", "a1", "1) Administer a PRN dose of opioid pain medication"),
            ("stem", "a2", "2) Elevate the client's left leg on pillows"),
            ("stem", "a3", "3) Notify the healthcare provider"),
            ("stem", "a4", "4) Perform a Doppler ultrasound of the left leg"),
            ("a1", "a1a", "a) Give Morphine"),
            ("a1", "a1b", "b) Give Oxycodone"),
            ("a1", "a1c", "c) Give Hydromorphone"),
            ("a2", "a2a", "a) both legs"),
            ("a2", "a2b", "b) leg that hurts"),
            ("a2", "a2c", "c) opposite leg"),
            ("a3", "a3a", "a) get them right away"),
            ("a3", "a3b", "b) leave a message"),
            ("a3", "a3c", "c) that guy's a dick, i'll do it"),
            ("a4", "a4a", "a) doppler"),
            ("a4", "a4b", "b) 3d scan"),
            ("a4", "a4c", "c) 4d scan"),
        ],
    },
    {
        "name": "Scene Swap Test",
        "summary": ("Scene swap mechanics: Blank Sim and Kart Racing swap on every "
                    "step. Rebuilt from cache salvage."),
        "nodes": [
            ("n1", "Blank Sim", "Blank Sim", "START", 60, 40,
             [("Scene", "Blank Sim", "OAR-BlankSim(1X1).tgz", None, True)]),
            ("n2", "Kart Racing", "Kart Racing", "MIDDLE", 60, 200,
             [("Scene", "Kart Racing", "OAR-Kart-Racing(1X1).tgz", None, True)]),
            ("n3", "Blank Sim", "Blank Sim", "MIDDLE", 60, 340,
             [("Scene", "Blank Sim", "OAR-BlankSim(1X1).tgz", None, True)]),
            ("n4", "Kart Racing", "Kart Racing", "END", 420, 180,
             [("Scene", "Kart Racing", "OAR-Kart-Racing(1X1).tgz", None, False)]),
            ("n5", "Blank Sim", "Blank Sim", "END", 420, 260,
             [("Scene", "Blank Sim", "OAR-BlankSim(1X1).tgz", None, False)]),
            ("n6", "Kart Racing", "Kart Racing", "END", 420, 340,
             [("Scene", "Kart Racing", "OAR-Kart-Racing(1X1).tgz", None, False)]),
            ("n7", "Blank Sim", "Blank Sim", "END", 420, 420,
             [("Scene", "Blank Sim", "OAR-BlankSim(1X1).tgz", None, False),
              ("Scene", "", "OAR-Faraway(1X1).tgz", None, True),
              ("SLSound", "welcome", "ping", "parcel", False)]),
        ],
        "links": [("n1", "n2", "Go left"), ("n1", "n3", "Go right"),
                  ("n2", "n4", "Take A"), ("n2", "n5", "Take B"),
                  ("n3", "n6", "Take A"), ("n3", "n7", "Take B")],
    },
    {
        "name": "Chest pain 101",
        "summary": ("Mr Bell, pale and sweating with chest pain. Links and assets "
                    "rebuilt from cache salvage; node text needs a rewrite."),
        # Placeholder text only: loaded, but left as a draft until someone rewrites it.
        "draft": True,
        "nodes": [
            ("n1", "Mr Bell", LOST_TEXT, "START", 60, 40,
             [("Scene", "", "OAR-BlankSim(1X1).tgz", None, True),
              ("SLAnimation", "windsurf_left", "windsurf_left", "parcel", False)]),
            ("n2", "Assess", LOST_TEXT, "MIDDLE", 60, 220,
             [("Scene", "", "OAR-Faraway(1X1).tgz", None, True)]),
            ("n3", "Oxygen", LOST_TEXT, "MIDDLE", 60, 360,
             [("Scene", "", "OAR-Kart-Racing(1X1).tgz", None, True)]),
            ("n4", "ECG", LOST_TEXT, "MIDDLE", 60, 500,
             [("Scene", "Welcome Center First", "OAR-WelcomeCenter(1X1).tgz", None, False)]),
            ("n5", "Reassess", LOST_TEXT, "END", 420, 500,
             [("Scene", "Free Island", "OAR-Free_Isle(1X1).tgz", None, False)]),
        ],
        "links": [("n1", "n2", "Begin"), ("n2", "n3", "Examine"),
                  ("n3", "n4", "Give oxygen"), ("n3", "n1", "Begin Again"),
                  ("n4", "n5", "Order ECG")],
    },
    {
        "name": "Patient Anamnesis",
        "summary": ("Interview the patient, read the clinical exam and radiography "
                    "results, give the medication and report the status."),
        "nodes": [
            ("n1", "Patient Anamnesis",
             "The patient is interviewed: history, complaints and current status are "
             "recorded. Choose what to request first.", "START", 60, 40, []),
            ("n2", "Results of the Clinical Exams",
             "The clinical exam results are back: vitals and lab work are reviewed. "
             "Choose the next step.", "MIDDLE", 60, 220, []),
            ("n3", "Results of the Radiography",
             "The radiography is back and the images are read. Choose the next step.",
             "MIDDLE", 60, 380, []),
            ("n4", "Report of the Patient Status after the Medication",
             "The medication has been given and the patient is reassessed. This is the "
             "end of the path.", "END", 420, 300, []),
        ],
        "links": [("n1", "n2", "Request clinical exams"),
                  ("n1", "n3", "Request a radiography"),
                  ("n2", "n3", "Request a radiography"),
                  ("n2", "n4", "Administer a medication"),
                  ("n3", "n4", "Administer a medication")],
    },
]


class Failure(Exception):
    pass


def api(base: str, method: str, path: str, payload=None) -> "tuple[int, Any]":
    data = None if payload is None else json.dumps(payload).encode()
    req = urllib.request.Request(base + path, data=data, method=method,
                                 headers={"Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            body = resp.read().decode()
            return resp.status, (json.loads(body) if body else None)
    except urllib.error.HTTPError as err:
        body = err.read().decode()
        try:
            return err.code, json.loads(body)
        except ValueError:
            return err.code, body
    except OSError as err:
        raise Failure("cannot reach %s: %s" % (base, err))


def slug_of(name):
    out = []
    for ch in name.lower():
        if ch.isalnum():
            out.append(ch)
        elif out and out[-1] != "-":
            out.append("-")
    return "".join(out).strip("-")


def mongo_eval(container, script):
    proc = subprocess.run(["podman", "exec", container, "mongosh", "--quiet", DB_NAME,
                           "--eval", script],
                          capture_output=True, text=True)
    if proc.returncode != 0:
        raise Failure("mongosh in %s failed: %s" % (container, proc.stderr.strip()))
    return proc.stdout.strip()


def clear(base, container):
    """Delete only the test maps, by slug, then repoint a stale current map."""
    slugs = [slug_of(spec["name"]) for spec in MAPS]
    quoted = ", ".join('"%s"' % s for s in slugs)
    script = (
        'const scope = {slug: {$in: [%s]}};'
        'print("before", db.ariadne_maps.countDocuments({}));'
        'print("deleted", db.ariadne_maps.deleteMany(scope).deletedCount);'
        'print("after", db.ariadne_maps.countDocuments({}));'
        'db.ariadne_current.updateOne({_id: "current", slug: {$in: [%s]}},'
        '  {$set: {slug: null}});'
        'print("current", JSON.stringify(db.ariadne_current.findOne({_id: "current"})));'
    ) % (quoted, quoted)
    print(mongo_eval(container, script))


def load(base, spec):
    slug = slug_of(spec["name"])
    status, existing = api(base, "GET", "/maps/" + slug)
    if status == 200:
        print("skip %s (already loaded, status %s)" % (slug, existing["status"]))
        return slug, False
    status, created = api(base, "POST", "/maps",
                          {"name": spec["name"], "summary": spec["summary"]})
    if status != 201:
        raise Failure("map create failed for %s: %s %s" % (slug, status, created))
    slug = created["slug"]
    ids = {}
    assets = 0
    for key, title, text, ntype, x, y, node_assets in spec["nodes"]:
        status, node = api(base, "POST", "/maps/%s/nodes" % slug,
                           {"title": title, "text": text, "type": ntype, "x": x, "y": y})
        if status != 201:
            raise Failure("node %s failed: %s %s" % (key, status, node))
        ids[key] = node["id"]
        for atype, aname, avalue, atarget, adisplace in node_assets:
            status, asset = api(base, "POST", "/maps/%s/nodes/%d/assets"
                                % (slug, ids[key]),
                                {"type": atype, "name": aname, "value": avalue,
                                 "target": atarget, "displace": adisplace})
            if status != 201:
                raise Failure("asset %s on %s failed: %s %s"
                              % (avalue, key, status, asset))
            assets += 1
    for parent, child, label in spec["links"]:
        status, link = api(base, "POST", "/maps/%s/nodes/%d/links" % (slug, ids[parent]),
                           {"toNodeId": ids[child], "label": label})
        if status != 201:
            raise Failure("link %s -> %s failed: %s %s" % (parent, child, status, link))
    status, nodes = api(base, "GET", "/maps/%s/nodes" % slug)
    print("loaded %s: %d nodes, %d links, %d assets"
          % (slug, len(nodes), len(spec["links"]), assets))
    return slug, True


def publish(base, slug):
    status, result = api(base, "POST", "/maps/%s/validate" % slug)
    if status != 200 or not result.get("valid"):
        raise Failure("map %s does not validate: %s %s" % (slug, status, result))
    status, map_doc = api(base, "POST", "/maps/%s/publish" % slug)
    if status != 200:
        raise Failure("publish %s failed: %s %s" % (slug, status, map_doc))
    print("published %s (revision %s)" % (slug, map_doc["revision"]))


def show(base):
    status, maps = api(base, "GET", "/maps")
    if status != 200:
        raise Failure("map list failed: %s %s" % (status, maps))
    if not maps:
        print("no maps on the server")
        return
    for m in maps:
        print("%-45s %-9s rev %-3s start %-3s %s"
              % (m["slug"], m["status"], m["revision"], m["startNodeId"], m["name"]))


def main(argv=None):
    parser = argparse.ArgumentParser(description="Load the Ariadne test maps.")
    parser.add_argument("--base", default=DEFAULT_BASE,
                        help="authoring API root (default %(default)s)")
    parser.add_argument("--container", default=DEFAULT_CONTAINER,
                        help="Mongo container used by --clear (default %(default)s)")
    parser.add_argument("--clear", action="store_true",
                        help="delete these test maps from Mongo before loading")
    parser.add_argument("--no-publish", action="store_true",
                        help="leave every map as a draft")
    parser.add_argument("--current", metavar="SLUG",
                        help="publish this map and make it the current one")
    parser.add_argument("--list", action="store_true", help="list maps and exit")
    args = parser.parse_args(argv)

    try:
        if args.list:
            show(args.base)
            return 0
        if args.clear:
            clear(args.base, args.container)
        for spec in MAPS:
            load(args.base, spec)
        if not args.no_publish:
            for spec in MAPS:
                slug = slug_of(spec["name"])
                if spec.get("draft"):
                    print("draft %s (not published)" % slug)
                    continue
                status, map_doc = api(args.base, "GET", "/maps/" + slug)
                if status == 200 and map_doc["status"] == "PUBLISHED":
                    print("skip publish %s (already published, rev %s)"
                          % (slug, map_doc["revision"]))
                    continue
                publish(args.base, slug)
        if args.current:
            status, map_doc = api(args.base, "POST", "/current",
                                  {"slug": args.current})
            if status != 200:
                raise Failure("set current %s failed: %s %s"
                              % (args.current, status, map_doc))
            print("current map: %s" % map_doc["slug"])
        show(args.base)
        return 0
    except Failure as err:
        print("error: %s" % err, file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
