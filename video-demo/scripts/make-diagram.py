from PIL import Image, ImageDraw, ImageFont
from pathlib import Path

root = Path(__file__).resolve().parents[1]
font_file = r'C:\Windows\Fonts\msyh.ttc'
bold_file = r'C:\Windows\Fonts\msyhbd.ttc'
im = Image.new('RGB', (1400, 900), '#f7f4eb')
d = ImageDraw.Draw(im)
def font(size, bold=False):
    return ImageFont.truetype(bold_file if bold else font_file, size)
def text(x,y,s,size=34,fill='#173f35',bold=False):
    d.text((x,y),s,font=font(size,bold),fill=fill)
text(70,55,'数据库系统原理 · 并发占位',48,bold=True)
text(70,125,'自制课件示意图｜初始仅剩 1 个名额',28,fill='#69766f')
for x, title in [(70,'请求 T1'), (740,'请求 T2')]:
    d.rounded_rectangle((x,215,x+590,430),radius=25,fill='white',outline='#c9d8d1',width=3)
    text(x+35,245,title,40,bold=True)
    text(x+35,320,'SELECT seats → 读到 1',34)
text(70,485,'风险：两个请求都判断“有名额”，可能同时写入。',34,bold=True)
d.rounded_rectangle((70,570,1330,775),radius=25,fill='#173f35')
text(105,600,'思考：如何让“检查并扣减”成为一次原子操作？',34,'white',True)
text(105,675,'UPDATE course SET seats=seats-1',29,'#e9d9a9')
text(105,720,'WHERE id=? AND seats>0',29,'#e9d9a9')
text(70,825,'课享 CourseShare · 原创教学示例 · CS-VIDEO-1118',24,fill='#69766f')
im.save(root/'raw'/'并发占位示意图-demo.png')
print('Created original teaching diagram')
