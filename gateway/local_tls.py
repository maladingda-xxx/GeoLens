"""Per-workspace USB certificate. Only the public CA enters the optional debug overlay."""
from datetime import datetime, timedelta, timezone
from ipaddress import ip_address
from pathlib import Path
import ssl

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec

ROOT = Path(__file__).resolve().parent / ".local"
CA = ROOT / "res/raw/geolens_usb_ca.pem"
CONFIG = ROOT / "res/xml/network_security_config.xml"
KEY = ROOT / "localhost.key"
CERT = ROOT / "localhost.pem"


def prepare():
    now = datetime.now(timezone.utc)
    if not all(path.is_file() for path in [KEY, CERT, CA]) or (
        x509.load_pem_x509_certificate(CERT.read_bytes()).not_valid_after_utc < now + timedelta(days=1)
    ):
        CA.parent.mkdir(parents=True, exist_ok=True)
        signing = ec.generate_private_key(ec.SECP256R1())
        local = ec.generate_private_key(ec.SECP256R1())
        issuer = x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME, "GeoLens USB local CA")])

        def builder(key, name, ca):
            return (x509.CertificateBuilder().issuer_name(issuer).subject_name(name)
                    .public_key(key.public_key()).serial_number(x509.random_serial_number())
                    .not_valid_before(now - timedelta(days=1)).not_valid_after(now + timedelta(days=90))
                    .add_extension(x509.BasicConstraints(ca=ca, path_length=0 if ca else None), critical=True)
                    .add_extension(x509.SubjectKeyIdentifier.from_public_key(key.public_key()), critical=False))

        authority = builder(signing, issuer, True).sign(signing, hashes.SHA256())
        subject = x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME, "localhost")])
        leaf = (builder(local, subject, False)
                .add_extension(x509.SubjectAlternativeName([x509.DNSName("localhost"),
                                                            x509.IPAddress(ip_address("127.0.0.1"))]), False)
                .add_extension(x509.ExtendedKeyUsage([x509.ExtendedKeyUsageOID.SERVER_AUTH]), False)
                .sign(signing, hashes.SHA256()))
        KEY.write_bytes(local.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8,
                                             serialization.NoEncryption()))
        CA.write_bytes(authority.public_bytes(serialization.Encoding.PEM))
        CERT.write_bytes(leaf.public_bytes(serialization.Encoding.PEM))
    CONFIG.parent.mkdir(parents=True, exist_ok=True)
    CONFIG.write_text("""<network-security-config>
    <base-config cleartextTrafficPermitted="false" />
    <domain-config cleartextTrafficPermitted="false">
        <domain>localhost</domain>
        <domain>127.0.0.1</domain>
        <trust-anchors><certificates src="@raw/geolens_usb_ca" /></trust-anchors>
    </domain-config>
</network-security-config>
""", encoding="utf-8")


def context():
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.load_cert_chain(CERT, KEY)
    return ctx


if __name__ == "__main__":
    prepare()
    context()
    print("USB TLS ready")
