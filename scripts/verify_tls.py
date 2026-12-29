#!/usr/bin/env python3
"""Verify TLS handshakes for every domain-scoped root PEM bundled in Bharat Info Hub."""
import concurrent.futures
import os
import socket
import ssl
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RAW = os.path.join(ROOT, "app", "src", "main", "res", "raw")
ROOT_YR = os.path.join(RAW, "isrg_root_yr.pem")
ROOT_YE = os.path.join(RAW, "isrg_root_ye.pem")
SECTIGO_R46 = os.path.join(RAW, "sectigo_r46.pem")

CHECKS = [
    ("upbhulekh.gov.in", ROOT_YR),
    ("upbhunaksha.gov.in", ROOT_YR),
    ("rccms.up.gov.in", ROOT_YR),
    ("services.ecourts.gov.in", ROOT_YR),
    ("www.upsc.gov.in", ROOT_YR),
    ("www.cbse.gov.in", ROOT_YR),
    ("www.gbshse.in", ROOT_YR),
    ("api.open-meteo.com", ROOT_YR),
    ("geocoding-api.open-meteo.com", ROOT_YR),
    ("wttr.in", ROOT_YR),
    ("api.data.gov.in", ROOT_YR),
    ("nfsa.gov.in", ROOT_YR),
    ("eservices.tn.gov.in", ROOT_YR),
    ("bhuiyan.cg.nic.in", ROOT_YR),
    ("bhulekh.ori.nic.in", ROOT_YR),
    ("ncert.nic.in", ROOT_YE),
    ("scholarships.gov.in", ROOT_YE),
    ("www.india.gov.in", ROOT_YE),
    ("boardresults.education.gov.in", ROOT_YE),
    ("upmsp.edu.in", ROOT_YE),
    ("nta.ac.in", SECTIGO_R46),
]


def verify(entry):
    host, cafile = entry
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
    ctx.minimum_version = ssl.TLSVersion.TLSv1_2
    ctx.check_hostname = True
    ctx.verify_mode = ssl.CERT_REQUIRED
    ctx.load_verify_locations(cafile=cafile)
    try:
        with socket.create_connection((host, 443), timeout=10) as sock:
            with ctx.wrap_socket(sock, server_hostname=host) as ssock:
                cert = ssock.getpeercert()
                iss = dict(x[0] for x in cert.get("issuer", ()))
                return True, f"PASS {host:32s} | {ssock.version()} | {iss.get('commonName', '?')} | {os.path.basename(cafile)}"
    except Exception as exc:
        return False, f"FAIL {host:32s} | {type(exc).__name__}: {exc} | {os.path.basename(cafile)}"


def main():
    failed = 0
    with concurrent.futures.ThreadPoolExecutor(max_workers=10) as ex:
        for ok, line in ex.map(verify, CHECKS):
            print(line)
            if not ok:
                failed += 1
    print(f"\nSummary: {len(CHECKS) - failed}/{len(CHECKS)} passed")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
