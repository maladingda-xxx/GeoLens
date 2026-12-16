"""Adapt UNESCO EG0001 (CC BY-SA 4.0) into the offline park index. Run from repository root."""
import json
import sys
from pathlib import Path

NAMES = {
    "Arxan": "阿尔山",
    "Fangshan": "房山",
    "Huanggang Dabieshan": "黄冈大别山",
    "Jingpohu": "镜泊湖",
    "Keketuohai": "可可托海",
    "Lushan": "庐山",
    "Wangwushan-Daimeishan": "王屋山黛眉山",
    "Xiangxi": "湘西",
    "Xingwen": "兴文",
    "Yanqing": "延庆",
    "Zhangjiajie": "张家界",
    "Zigong": "自贡",
    "Yimengshan": "沂蒙山",
    "Wugongshan": "武功山",
    "Xingyi": "兴义",
    "Changshan": "常山",
    "Alxa Desert": "阿拉善沙漠",
    "Guangwushan-Nuoshuihe": "光雾山诺水河",
    "Hexigten": "克什克腾",
    "Longhushan": "龙虎山",
    "Mount Kunlun": "昆仑山",
    "Ningde": "宁德",
    "Qinling Zhongnanshan": "秦岭终南山",
    "Jiuhuashan": "九华山",
    "Sanqingshan": "三清山",
    "Shennongjia": "神农架",
    "Yandangshan": "雁荡山",
    "Yuntaishan": "云台山",
    "Enshi Grand Canyon-Tenglongdong Cave": "恩施大峡谷腾龙洞",
    "Longyan": "龙岩",
    "Mount Changbaishan": "长白山",
    "Yunyang": "云阳",
    "Mt. Siguniang": "四姑娘山",
    "Huangshan": "黄山",
    "Tianzhushan": "天柱山",
    "Dali-Cangshan": "大理苍山",
    "Danxiashan": "丹霞山",
    "Dunhuang": "敦煌",
    "Funiushan": "伏牛山",
    "Hong Kong": "香港",
    "Leiqiong": "雷琼",
    "Leye Fengshan": "乐业凤山",
    "Shilin": "石林",
    "Songshan": "嵩山",
    "Taining": "泰宁",
    "Taishan": "泰山",
    "Wudalianchi": "五大连池",
    "Zhangye": "张掖",
    "Zhijindong Cave": "织金洞",
    "Linxia": "临夏",
    "Kanbula": "坎布拉"
}
TERMS = {"karst": "岩溶", "granite": "花岗岩", "volcanic": "火山", "sandstone": "砂岩",
         "fossil": "化石", "glaci": "冰川", "limestone": "石灰岩", "basalt": "玄武岩",
         "cave": "洞穴", "dune": "沙丘", "canyon": "峡谷", "waterfall": "瀑布",
         "metamorphic": "变质岩", "sedimentary": "沉积岩", "tectonic": "构造运动"}
parks = []
for row in json.loads(Path(sys.argv[1]).read_bytes()):
    english = row["title_en"].split(" UNESCO")[0]
    assert row["url"].startswith("https://www.unesco.org/")
    note = row["description"].lower()
    tags = [name for term, name in TERMS.items() if term in note]
    parks.append(dict(name=NAMES.get(english, english), english=english, link=row["url"],
                      tags=tags, **row["coordinates"]))
data = dict(source="UNESCO Global Geoparks, EG0001, 2026-11-17",
            url="https://data.unesco.org/explore/dataset/eg0001/",
            license="https://creativecommons.org/licenses/by-sa/4.0/",
            changes="Selected fields, adapted names, added keyword index from descriptions",
            parks=sorted(parks, key=lambda r: r["english"]))
Path("core/data/src/main/assets/field/parks.json").write_text(
    json.dumps(data, ensure_ascii=False, indent=2) + chr(10), encoding="utf8", newline=chr(10))
