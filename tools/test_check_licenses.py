#!/usr/bin/env python3
import importlib.util
import tempfile
from pathlib import Path

spec = importlib.util.spec_from_file_location("check", Path(__file__).with_name("check-licenses.py"))
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)


def pom(cache: Path, name: str, licence: str):
    folder = cache / "g" / name / "1" / "hash"
    folder.mkdir(parents=True)
    body = f"<licenses><license><name>{licence}</name></license></licenses>" if licence else ""
    (folder / f"{name}-1.pom").write_text(f'<project xmlns="http://maven.apache.org/POM/4.0.0">{body}</project>')


with tempfile.TemporaryDirectory() as temp:
    cache = Path(temp)
    pom(cache, "good", "The Apache Software License, Version 2.0")
    for name, licence in [("gpl", "GNU General Public License v3"), ("lgpl", "GNU LGPL 2.1"), ("none", "")]:
        pom(cache, name, licence)
    report = cache / "report.txt"
    report.write_text("+--- g:good:1\n")
    assert check.main(str(report), temp) == 0
    for name in ("gpl", "lgpl", "none", "missing"):
        report.write_text(f"+--- g:good:1\n|    \\--- g:{name}:1\n")
        assert check.main(str(report), temp) == 1, name
    assert check.coordinates("+--- a:b:1 -> 2 (*)\n\\--- c:d -> 3\n") == [("a", "b", "2"), ("c", "d", "3")]
print("OK")
