import sys
from pathlib import PurePosixPath
from zipfile import ZipFile


def verify_archive(path):
    with ZipFile(path) as archive:
        entries = archive.namelist()

    if "BOOT-INF/classes/application.yaml" not in entries:
        raise SystemExit("API archive is missing the default Spring configuration")

    for entry in entries:
        if any(part.startswith(("application-local.", ".env")) for part in PurePosixPath(entry).parts):
            raise SystemExit("API archive contains development-only configuration")

    print("PASS API archive includes runtime configuration and excludes development-only configuration")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("Usage: verify-api-packaging.py <boot-jar>")
    verify_archive(sys.argv[1])
