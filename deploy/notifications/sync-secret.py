"""Copy only the two Telegram fields from the Vault-backed API Secret, via stdin."""
import argparse
import base64
import json
import re
import subprocess
import sys


def kube(namespace, *args, obj=None):
    result = subprocess.run(
        ["kubectl", "--context", "oke-prod", "--request-timeout=20s", "-n", namespace, *args],
        input=json.dumps(obj).encode() if obj else None,
        capture_output=True,
    )
    if result.returncode:
        # kubectl error details may include the submitted Secret.
        sys.exit("Kubernetes operation failed: " + args[0])
    return result.stdout


def fields(namespace, name, token, chat):
    selector = "{.data." + token + "},{.data." + chat + "}"
    values = kube(namespace, "get", "secret", name, "-o", "jsonpath=" + selector)
    encoded = values.decode("ascii").split(",")
    if len(encoded) != 2:
        sys.exit("Missing notification settings")
    return dict(zip(("token", "chat"), encoded))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply", action="store_true", help="Update the relay Secret")
    args = parser.parse_args()
    source = "ott-api-secrets"
    target = "ott-notification-relay"
    kube("ott", "wait", "--for=condition=Ready", "externalsecret/" + source, "--timeout=15s")
    data = fields("ott", source, "TELEGRAM_BOT_TOKEN", "TELEGRAM_CHAT_ID")
    for field, pattern in (("token", rb"[0-9]+:[\w-]{20,}"), ("chat", rb"-?[0-9]+")):
        if not re.fullmatch(pattern, base64.b64decode(data[field], validate=True)):
            sys.exit("Invalid source field: " + field)

    if args.apply:
        kube("argocd", "apply", "--server-side", "--field-manager=ott-notifications",
             "-f", "-", "-o", "name", obj={
                 "apiVersion": "v1", "kind": "Secret", "type": "Opaque",
                 "metadata": {"name": target, "namespace": "argocd"}, "data": data,
             })
    if fields("argocd", target, "token", "chat") != data:
        sys.exit("Relay Secret differs from the API Secret")
    print("Notification Secret matches the Vault-backed API Secret")


if __name__ == "__main__":
    main()
