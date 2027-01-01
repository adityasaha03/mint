"""Make a one-day lab identity. Never changes browser trust. Run only for an isolated test LAN."""
import argparse
import hashlib
import ipaddress
import os
import secrets
import subprocess
import tempfile
from pathlib import Path

parser=argparse.ArgumentParser()
parser.add_argument('address',type=ipaddress.IPv4Address)
parser.add_argument('--device',help='Serial of a USB-connected disposable device. Omit for a dry run.')
parser.add_argument('--pc-manager',action='store_true',help='Provision the PC-enabled Mint debug APK instead of Mint Lab.')
parser.add_argument('--private-folder',type=Path,help='Write a temporary encrypted identity and public trust root into a new, private folder for manual USB transfer.')
args=parser.parse_args()
if args.private_folder and args.device:
    parser.error('Choose USB transfer or debug ADB, not both.')
if args.private_folder and args.private_folder.exists():
    parser.error('Use a new folder for each identity.')
package='dev.mint.mobile' if args.pc_manager else 'dev.mint.probe'
if not any(args.address in ipaddress.ip_network(n) for n in ('10.0.0.0/8','172.16.0.0/12','192.168.0.0/16')):
    parser.error('Use the private IPv4 address assigned to the lab phone.')
out=Path('mint-lab-root.cer')
if args.device and out.exists():
    parser.error('Move the previous root out of this folder first.')
with tempfile.TemporaryDirectory() as work:
    tmp=Path(work)
    password=secrets.token_hex(10)
    def openssl(*argv):
        subprocess.run(['openssl',*argv],cwd=tmp,env=dict(os.environ,LAB_PASSWORD=password),
                       capture_output=True,check=True)
    openssl('req','-x509','-newkey','rsa:2048','-nodes','-days','1','-subj','/CN=Mint lab '+secrets.token_hex(6),
            '-addext','basicConstraints=critical,CA:TRUE,pathlen:0','-addext','keyUsage=critical,keyCertSign,cRLSign',
            '-keyout','ca.key','-out','ca.pem')
    openssl('req','-newkey','rsa:2048','-nodes','-subj','/CN='+str(args.address),
            '-keyout','leaf.key','-out','leaf.csr')
    (tmp/'ext').write_text('subjectAltName=IP:'+str(args.address)+'\nextendedKeyUsage=serverAuth\nbasicConstraints=CA:FALSE\n')
    openssl('x509','-req','-in','leaf.csr','-CA','ca.pem','-CAkey','ca.key',
            '-CAcreateserial','-days','1','-extfile','ext','-out','leaf.pem')
    openssl('verify','-CAfile','ca.pem','-verify_ip',str(args.address),'leaf.pem')
    openssl('pkcs12','-export','-in','leaf.pem','-inkey','leaf.key','-out','lab.p12','-passout','env:LAB_PASSWORD')
    openssl('x509','-in','ca.pem','-outform','DER','-out','ca.cer')
    if args.private_folder:
        if not __import__('sys').stdout.isatty():
            raise RuntimeError('Run interactively so the password is not written into a log')
        args.private_folder.mkdir(mode=0o700)
        for source,destination in [('ca.cer','mint-lab-root.cer'),('lab.p12','mint-phone.p12')]:
            file=args.private_folder/destination
            with file.open('xb') as handle:
                handle.write((tmp/source).read_bytes())
            file.chmod(0o600)
        print('Root SHA-256',hashlib.sha256((tmp/'ca.cer').read_bytes()).hexdigest())
        print('Phone file SHA-256',hashlib.sha256((tmp/'lab.p12').read_bytes()).hexdigest())
        print('Private password for the phone',password)
    elif args.device:
        payload=(tmp/'lab.p12').read_bytes()
        subprocess.run(['adb','-s',args.device,'shell','run-as',package,'mkdir','-p','files'],check=True)
        cmd=['adb','-s',args.device,'exec-in','run-as',package,'dd','of=files/lab.p12']
        subprocess.run(cmd,input=payload,check=True)
        check=subprocess.check_output(['adb','-s',args.device,'exec-out','run-as',package,'sha256sum','files/lab.p12'])
        if check.split()[0].decode()!=hashlib.sha256(payload).hexdigest():
            raise RuntimeError('Provisioning failed')
        out.write_bytes((tmp/'ca.cer').read_bytes())
        print('Root SHA-256',hashlib.sha256(out.read_bytes()).hexdigest())
        print('Private lab password, type only on the phone',password)
    else:
        print('Dry run verified the address and chain. No files retained.')
