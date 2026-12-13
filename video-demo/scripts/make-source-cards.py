from pathlib import Path
import json
from PIL import Image, ImageDraw, ImageFont

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'source-cards'
OUT.mkdir(exist_ok=True)
W,H=1920,1080
BG='#f5f2e8'; INK='#173f35'; MUTED='#66756c'; GOLD='#b6984e'; LINE='#d7dfd5'
FONT=r'C:\Windows\Fonts\msyh.ttc'
BOLD=r'C:\Windows\Fonts\msyhbd.ttc'
def ft(size,bold=False): return ImageFont.truetype(BOLD if bold else FONT,size)

scenes=[
 ('00-title',0,18,'title','课享 CourseShare','面向课程资料的 AI 学习平台', ['资料共享','带来源问答','可交互练习'],None),
 ('01-context',18,40,'context','让复习少一些断点','从“找得到”到“学得会”', ['找资料：从当前课程开始','理解问题：回到资料核对','检验掌握：作答并留下记录'],None),
 ('02-home',40,60,'phone','从熟悉的课程开始','首页 · 课程目录 · AI 助教', ['热门课程入口','课程资料集中组织','在课程场景中提问'],'home.jpg'),
 ('03-search',60,77,'phone','快速找到目标课程','搜索“数据库”', ['按课程名称检索','查看院系与资料数量','进入数据库系统原理'],'course-search.jpg'),
 ('04-course',77,95,'phone','把资料留在课程里','课程详情与本地收藏', ['资料与讨论集中展示','课件 / 作业 / 试卷 / 其他','收藏保存在当前浏览器'],'course-favorite.jpg'),
 ('05-upload',95,114,'phone','补充一份复习资料','自制：并发占位复习卡', ['选择文件并填写标题','补充分类与简介','真实提交到当前课程'],'upload-ready.jpg'),
 ('06-indexing',114,131,'phone','上传之后，继续建立索引','资料上传 ≠ AI 入库', ['课程列表回读到新文件','页面显示“AI 索引中”','解析、分块、向量化'],'material-indexing.jpg'),
 ('07-indexed',131,145,'phone','同一份资料，已入库','本次真实上传与索引结果', ['复习卡在课程中可见','状态显示“已入库”','处理等待已剪辑'],'material-indexed.jpg'),
 ('08-question',145,171,'phone','让解释有据可查','本课资料问答 · 并发占位', ['问题来自课程练习','检索本课程资料','回答展示资料名与段落'],'ai-sources.jpg'),
 ('09-grounding',171,199,'phone','回到原文，核对结论','“先读再写”为何会冲突？', ['两个请求可能同时读到 1','条件 UPDATE 检查并扣减','写入失败则回滚事务'],'ai-sources.jpg'),
 ('10-boundary',199,225,'phone','区分课程资料与通用知识','以当次真实来源提示为准', ['资料覆盖：展示引用','资料未覆盖：明确说明','保留“通用知识”标记'],'ai-general.jpg'),
 ('11-generate',225,248,'phone','把理解转成可做的题','真实生成两道单选题', ['题卡标注“基于课程资料”','四个选项，可直接作答','结果附答案与解析'],'quiz-before.jpg'),
 ('12-correct',248,267,'phone','作答后，获得即时反馈','第一题：并发风险', ['选择两个请求都读到 1','页面显示“答对了”','本次作答已记录'],'quiz-correct.jpg'),
 ('13-wrong',267,282,'phone','答错时，看到判断依据','第二题：联合索引的前导列', ['演示故意选择错误项','页面显示“答错了”','解析提示用 EXPLAIN 核对'],'quiz-wrong.jpg'),
 ('14-notebook',282,300,'phone','留下可回看的复习线索','同一道错题，回读成功', ['错题本保留题目与作答','显示正确答案和解析','便于定位易混淆的知识点'],'wrong-book.jpg'),
 ('15-image',300,319,'diagram','课件图片也能成为问题','自制教学图 · 非真实学生资料', ['先确认图片内容，再提问'], '../raw/并发占位示意图-demo.png'),
 ('16-vision',319,345,'phone','从图示中识别关键条件','本次真实图片问答结果', ['初始仅剩 1 个名额','T1、T2 均读取到 1','解释原子更新的作用'],'vision-result.jpg'),
 ('17-stats',345,363,'desktop','管理端：看见资料与用户','真实演示库统计，不代表运营规模', [],'admin-stats.jpg'),
 ('18-materials',363,383,'desktop','按课程筛选，核对同一份资料','资料治理 · 数据库系统原理', [],'admin-materials.jpg'),
 ('19-reports',383,395,'desktop','内容问题有独立处理入口','展示举报理由与处理选项；本次不处理已有事项', [],'admin-reports.jpg'),
 ('20-courses',395,405,'desktop','正式课程由后台维护','课程名称 · 院系 · 学分 · 资料数量', [],'admin-courses.jpg'),
 ('21-architecture',405,429,'architecture','业务与 AI 分层协作','架构示意 · 以当前仓库实现为依据', [],None),
 ('22-pipeline',429,450,'pipeline','AI 输出连接真实学习操作','检索解释 → 结构化题卡 → 服务端记录', [],None),
 ('23-end',450,470,'end','让资料成为学习的起点','课享 CourseShare', ['按课程找资料','带着出处理解问题','通过练习留下复习线索'],None)
]

def tx(d,xy,s,size=36,color=INK,bold=False): d.text(xy,s,font=ft(size,bold),fill=color)
def wrapped(d,x,y,s,width,size=36,color=INK,bold=False,gap=14):
    line=''
    for ch in s:
        if d.textlength(line+ch,font=ft(size,bold))>width:
            tx(d,(x,y),line,size,color,bold); y+=size+gap; line=ch
        else: line+=ch
    if line: tx(d,(x,y),line,size,color,bold); y+=size+gap
    return y
def base(i,heading,sub):
    im=Image.new('RGB',(W,H),BG); d=ImageDraw.Draw(im)
    d.rectangle((0,0,W,13),fill=INK)
    tx(d,(80,48),'COURSESHARE / PRODUCT DEMO',25,MUTED,True)
    tx(d,(1740,48),f'{i+1:02d} / 24',24,MUTED)
    d.line((80,105,1840,105),fill=LINE,width=2)
    tx(d,(80,1024),'课享 CourseShare  ·  公网演示环境  ·  2026.11',22,MUTED)
    return im,d
def fit_paste(im,p,box):
    src=Image.open(p).convert('RGB'); x,y,bw,bh=box
    ratio=min(bw/src.width,bh/src.height)
    src=src.resize((int(src.width*ratio),int(src.height*ratio)),Image.Resampling.LANCZOS)
    im.paste(src,(x+(bw-src.width)//2,y+(bh-src.height)//2))
def node(d,box,title,desc):
    d.rounded_rectangle(box,radius=22,fill='white',outline=LINE,width=3)
    x,y,x2,y2=box
    tx(d,(x+28,y+23),title,36,INK,True)
    wrapped(d,x+28,y+85,desc,x2-x-55,27,MUTED)

for i,(name,start,end,kind,title,sub,points,source) in enumerate(scenes):
    im,d=base(i,title,sub)
    if kind=='phone':
        tx(d,(85,168),title,61,INK,True)
        wrapped(d,88,270,sub,975,34,MUTED)
        y=420
        for j,p in enumerate(points):
            d.ellipse((90,y+10,105,y+25),fill=GOLD)
            y=wrapped(d,135,y,p,900,39,INK,False,18)+44
        d.rounded_rectangle((1160,133,1840,1000),radius=30,fill='white',outline=LINE,width=3)
        fit_paste(im,ROOT/'screenshots'/source,(1175,150,650,832))
    elif kind=='desktop':
        tx(d,(80,130),title,49,INK,True); tx(d,(82,194),sub,28,MUTED)
        fit_paste(im,ROOT/'screenshots'/source,(115,252,1690,742))
    elif kind=='diagram':
        tx(d,(80,140),title,57,INK,True); tx(d,(82,220),sub,30,MUTED)
        fit_paste(im,ROOT/'screenshots'/source,(285,285,1350,685))
    elif kind=='architecture':
        tx(d,(80,142),title,61,INK,True); tx(d,(82,230),sub,30,MUTED)
        node(d,(85,340,550,525),'H5 客户端 / 管理端','按课程组织资料、问答与练习')
        node(d,(725,340,1190,525),'业务后端','身份校验 · 课程与资料 · AI 网关')
        node(d,(1365,340,1830,525),'AI 引擎','课程范围检索 · 模型调用 · SSE')
        tx(d,(595,390),'→',70,GOLD,True); tx(d,(1235,390),'→',70,GOLD,True)
        node(d,(725,680,1190,850),'MySQL','业务数据与资料信息')
        node(d,(1365,680,1830,850),'PostgreSQL / PGVector','课程文档分块与向量检索')
        d.line((960,525,960,680),fill=GOLD,width=5); d.line((1600,525,1600,680),fill=GOLD,width=5)
        tx(d,(90,800),'JWT / 服务间鉴权 / SSE',31,INK,True)
        tx(d,(90,860),'浏览器经业务网关访问 AI 引擎',27,MUTED)
    elif kind=='pipeline':
        tx(d,(80,145),title,61,INK,True); tx(d,(82,235),sub,32,MUTED)
        for j,(h,b) in enumerate([('01 资料','上传 · 解析 · 分块 · 向量化'),('02 问答','课程范围检索 · 来源可核对'),('03 练习','结构化题卡 · 服务端判分'),('04 回看','保留作答 · 错题与解析')]):
            y=345+j*150
            d.rounded_rectangle((100,y,1815,y+120),radius=20,fill='white',outline=LINE,width=2)
            tx(d,(140,y+32),h,37,INK,True); tx(d,(580,y+34),b,34,MUTED)
    else:
        if kind=='title':
            tx(d,(105,230),title,104,INK,True); tx(d,(112,382),sub,51,MUTED)
        else:
            tx(d,(105,205),title,78,INK,True); tx(d,(112,330),sub,44,MUTED)
        for j,p in enumerate(points):
            y=540+j*125
            d.rounded_rectangle((110,y,1800,y+97),radius=24,fill='white',outline=LINE,width=2)
            tx(d,(145,y+24),p,39,INK,j==0)
        if kind=='end': tx(d,(110,940),'演示入口： https://116.62.225.224/h5/',29,MUTED)
    im.save(OUT/(name+'.png'),optimize=True)

manifest=[dict(file_name=s[0]+'.png',start=s[1],end=s[2],duration=s[2]-s[1],kind=s[3],title=s[4],source=s[7]) for s in scenes]
(ROOT/'scripts'/'scene-manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2),encoding='utf-8')
print(f'Prepared {len(scenes)} source cards, planned duration {sum(x["duration"] for x in manifest)} seconds')
