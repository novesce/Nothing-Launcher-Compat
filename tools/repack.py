# SPDX-License-Identifier: GPL-3.0-only
from zipfile import ZipFile, ZIP_STORED
from pathlib import Path
import struct,sys
device='--arm' in sys.argv
def manifest(x):
    # Locate minSdkVersion via the AXML resource map, and require the original integer.
    x=bytearray(x);p=8;count=0
    while p<len(x):
        k,h,n=struct.unpack_from('<HHI',x,p)
        if k==0x180:
            ids=struct.unpack_from('<%dI'%((n-h)//4),x,p+h)
            index=ids.index(0x0101020c)
        if k==0x102:
            start,stride,c=struct.unpack_from('<HHH',x,p+h+8)
            for i in range(c):
                a=p+h+start+i*stride
                if struct.unpack_from('<I',x,a+4)[0]==index:
                    assert x[a+15]==16 and struct.unpack_from('<I',x,a+16)[0]==37
                    struct.pack_into('<I',x,a+16,35);count+=1
        p+=n
    assert count==1
    # Add a launcher shortcut to the existing HOME filter, leaving all
    # original categories (including the unrelated proxy filter) intact.
    t,h,n,ns,styles,flags,off,soff=struct.unpack_from('<HHI5I',x,8)
    assert t==1 and h==28 and styles==flags==soff==0 and off==h+4*ns
    pool=8+off
    word='android.intent.category.LAUNCHER'
    old=(word+'_APP').encode('utf-16le')
    i=x.index(old)-2-pool
    idx=struct.unpack_from('<%dI'%ns,x,8+h).index(i)
    addition=struct.pack('<H',len(word))+word.encode('utf-16le')+bytes(2)
    addition+=bytes(-len(addition)%4)
    x[8+n:8+n]=addition
    x[pool:pool]=struct.pack('<I',n-off)
    struct.pack_into('<HHI5I',x,8,t,h,n+4+len(addition),ns+1,0,0,off+4,0)
    p=8+n+4+len(addition)
    while p<len(x):
        k,h,n=struct.unpack_from('<HHI',x,p)
        if k==0x102 and n==56 and struct.unpack_from('<I',x,p+52)[0]==idx:
            assert x[p+51]==3 and struct.unpack_from('<HHI',x,p+n)==(0x103,16,24)
            element=x[p:p+n+24]
            for field in [44,52]:struct.pack_into('<I',element,field,ns)
            x[p:p]=element
            struct.pack_into('<I',x,4,len(x))
            return x
        p+=n
    raise ValueError('No Home category found')
with ZipFile('merged.apk') as z,ZipFile('out/draft.apk','w',compression=ZIP_STORED) as out:
    for name in z.namelist():
        if name.startswith(('META-INF/MANIFEST.MF','stamp-cert-sha256')) or (name.startswith('META-INF/') and name.endswith(('.RSA','.DSA','.SF','.EC'))):continue
        if name.startswith('lib/') and not device: continue
        if name=='AndroidManifest.xml': data=manifest(z.read(name))
        elif name.endswith('.dex') and Path('out',name).is_file():data=Path('out',name).read_bytes()
        else:data=z.read(name)
        out.writestr(name,data)
    if 'classes6.dex' in z.namelist():
        raise ValueError('Unexpected dex layout')
    out.writestr('classes6.dex',Path('out/motion/classes.dex').read_bytes())
    for table in ('dynamic.arsc', 'extra.arsc'):
        out.writestr('assets/' + table, Path('out', table).read_bytes())
