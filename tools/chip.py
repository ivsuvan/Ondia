from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen
import unicodedata,shutil
rows="""A 0e11111f111111
B 1e11111e11111e
C 0f10101010100f
D 1e11111111111e
E 1f10101e10101f
F 1f10101e101010
G 0f10101711110f
H 1111111f111111
I 1f04040404041f
J 0702020202120c
K 11121418141211
L 1010101010101f
M 111b1515111111
N 11191513111111
O 0e11111111110e
P 1e11111e101010
Q 0e11111115120d
R 1e11111e141211
S 0f10100e01011e
T 1f040404040404
U 1111111111110e
V 111111110a0a04
W 1111111515150a
X 11110a040a1111
Y 11110a04040404
Z 1f01020408101f
0 0e11131519110e
1 040c040404040e
2 0e11010204081f
3 1e01010601011e
4 02060a121f0202
5 1f101e0101110e
6 0e10101e11110e
7 1f010204080808
8 0e11110e11110e
9 0e11110f01010e
. 00000000000606
: 000c0c000c0c00
· 0000040e040000
- 0000001f000000
_ 0000000000001f
/ 01010204081010
+ 0004041f040400
! 04040404040004
? 0e110102040004
( 02040808080402
) 08040202020408
' 04040000000000
, 00000000040408
# 0a1f0a0a0a1f0a
% 19190204081313
& 0c12140c151209
… 00000000000015"""
base={k:list(bytes.fromhex(v)) for k,v in (r.split() for r in rows.splitlines())}
base[' ']=[0]*7
accent={'\u0301':[2,4],'\u0300':[8,4],'\u0303':[9,22],'\u0308':[10],'\u0302':[4,10],'\u030a':[4,10,4]}
cmap={};glyphs={};met={}
def build(key,arr,width):
 pen=TTGlyphPen(None)
 for j,row in enumerate(reversed(arr)):
  i=0
  while i<5:
   if not row&(16>>i):i+=1;continue
   start=i
   while i<5 and row&(16>>i):i+=1
   x0,x1,y0=start*100,i*100,j*100
   pen.moveTo((x0,y0));pen.lineTo((x0,y0+100));pen.lineTo((x1,y0+100));pen.lineTo((x1,y0));pen.closePath()
 glyphs[key]=pen.glyph()
 met[key]=(width,0)
build('.notdef',[31,17,17,17,17,17,31],625)
for c in list(base)+list('ÁÉÍÓÚÀÈÌÒÙÑÃÕÄËÏÖÜÂÊÎÔÛÅ'):
 n=unicodedata.normalize('NFD',c)
 arr=(accent[n[1]]+[0] if len(n)>1 else [])+base[n[0]]
 label='uni%04X'%ord(c)
 build(label,arr,400 if c in " .:·,!'()" else 610)
 cmap[ord(c)]=label;cmap[ord(c.lower())]=label
f=FontBuilder(1000,isTTF=True)
f.setupGlyphOrder(list(glyphs));f.setupCharacterMap(cmap);f.setupGlyf(glyphs);f.setupHorizontalMetrics(met)
f.setupHorizontalHeader(ascent=970,descent=-140)
f.setupNameTable(dict(familyName="Ondia Chip",styleName="Regular",uniqueFontIdentifier="Ondia Chip 1",fullName="Ondia Chip",psName="OndiaChip",version="Version 1.0"))
f.setupOS2(sTypoAscender=970,sTypoDescender=-140,usWinAscent=1100,usWinDescent=140,sCapHeight=700,sxHeight=700)
f.setupPost();f.setupMaxp();f.save("Mac/ui/Chip.ttf")
shutil.copyfile('Mac/ui/Chip.ttf','Ondia/app/src/main/assets/Chip.ttf')
