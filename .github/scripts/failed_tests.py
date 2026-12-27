"""Prints the tests that failed, from the XML files Gradle writes: python3 failed_tests.py build/test-results"""
import pathlib
import sys
import xml.etree.ElementTree as ET

tests, failed = 0, 0
for f in sorted(pathlib.Path(sys.argv[1]).rglob("TEST-*.xml")):
    suite = ET.parse(f).getroot()
    tests += int(suite.get("tests", 0))
    for case in suite.iter("testcase"):
        for bad in case.findall("failure") + case.findall("error"):
            failed += 1
            print(f"FAILED {case.get('classname')} > {case.get('name')} ({case.get('time')} s)")
            print("\n".join("    " + line[:400] for line in (bad.text or "").splitlines()[:25]))
print(f"{tests} tests, {failed} failed")
