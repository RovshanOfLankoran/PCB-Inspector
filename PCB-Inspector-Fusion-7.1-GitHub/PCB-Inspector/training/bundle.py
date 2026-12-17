"""Repack weights; keep existing branches when only a subset is retrained."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
folder=Path(__file__).resolve().parents[1]/'models'
target=folder/'fusion.pcb'
parts={}
if target.exists():
    with ZipFile(target) as z:
        parts={name:z.read(name) for name in z.namelist()}
for name in 'real color joint surface focus xray trace2 grid2'.split():
    path=folder/(name+'.bin')
    if path.exists(): parts[path.name]=path.read_bytes()
    if path.name not in parts: raise FileNotFoundError(path)
with ZipFile(target.with_suffix('.tmp'),'w',ZIP_DEFLATED) as z:
    for name,content in parts.items():z.writestr(name,content)
target.with_suffix('.tmp').replace(target)
