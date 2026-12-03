"""Preserve Ninja dependency timestamps only when source content is unchanged."""
import hashlib,json,os,re,subprocess,sys
from pathlib import Path
root=Path(__file__).resolve().parents[1]
state=root/'TMessagesProj/.cxx/astragram-source-mtimes.json'
files=[root/p for p in subprocess.check_output(['git','ls-files','-z','TMessagesProj/jni'],cwd=root).decode().split('\0') if p]
files=[p for p in files if p.is_file() and not p.is_symlink()]
def digest(p):
 with p.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
mode=sys.argv[1]
if mode=='restore':
 restored=0
 if state.exists():
  previous=json.loads(state.read_text())
  for p in files:
   entry=previous.get(p.relative_to(root).as_posix())
   if entry and digest(p)==entry['sha256']:
    os.utime(p,ns=(entry['mtime_ns'],entry['mtime_ns']));restored+=1
 else:
  # Bootstrap caches created before the content manifest was introduced.
  match=re.search(r'-([0-9a-f]{40})(?:-|$)',os.environ.get('RESTORED_NATIVE_CACHE_KEY',''))
  if match:
   sha=match[1]
   try:
    subprocess.run(['git','fetch','--depth=1','origin',sha],cwd=root,check=True,stdout=subprocess.DEVNULL)
    changed=set(subprocess.check_output(['git','diff','--name-only','-z',sha,'HEAD','--','TMessagesProj/jni'],cwd=root).decode().split('\0'))
    old=set(subprocess.check_output(['git','ls-tree','-r','--name-only','-z',sha,'--','TMessagesProj/jni'],cwd=root).decode().split('\0'))
    for p in files:
     name=p.relative_to(root).as_posix()
     if name in old and name not in changed:
      os.utime(p,(946684800,946684800));restored+=1
   except subprocess.CalledProcessError:print('Older cache commit unavailable; Ninja will rebuild normally')
 print('Restored unchanged native source timestamps:',restored)
elif mode=='snapshot':
 state.parent.mkdir(parents=True,exist_ok=True)
 state.write_text(json.dumps({p.relative_to(root).as_posix():{'sha256':digest(p),'mtime_ns':p.stat().st_mtime_ns} for p in files}))
 print('Saved native source content manifest:',len(files))
else:raise SystemExit('Expected restore or snapshot')
