"""Turns content/shows*.txt (what a writer edits) into assets/shows.txt (what the app reads), adding a look for every character."""
import random, glob, os, re
here=os.path.dirname(os.path.abspath(__file__))
HAIR_F=["long dark wavy hair","sleek black bob","auburn curls","honey blonde waves","chestnut hair in a loose bun","long copper hair","short platinum hair","dark brown hair swept to one side","thick black curls","ash brown shoulder-length hair"]
HAIR_M=["short dark hair","swept-back black hair","tousled brown hair","dark blond hair","close-cropped black hair","wavy chestnut hair","salt and pepper hair","dark curly hair","shaved head and trimmed beard","sandy hair and light stubble"]
ANY=["Black","East Asian","South Asian","Latina|Latino","white","Middle Eastern","mixed-race","Mediterranean","white","Scandinavian"]
HINT=[("South Asian","Nair Rao Anand Sethi Kapoor Malhotra Rahman Menon Shah Haddad:x"),("East Asian","Zhou Tao Lan Jian Guo Sato Kwan Park Cho Tran Chen Tanaka Ito Sung Mei-Lin Jin Fang Zhao"),
("Black","Achebe Okafor Okoye Okonkwo Osei Bello Abara Okoro Adeyemi Reeves Greene Moore Cole:x"),("Latina|Latino","Navarro Reyes Ortiz Cruz Vega Vasquez Mendez Mendoza Castillo Morales Delgado Romero Cortez Ortega Marquez Santos Silva Duarte Alvarez Ruiz Baptista Costa Castellano"),
("Middle Eastern","Haddad Nasser Al-Rahim Demir Aslan Aydin Kerem Osman Nazari"),("Scandinavian","Solberg Lund Lindqvist Lindgren Berg Holm Larsen Lindholm Brandr Sigrun Ragnar Eirik Halden"),
("Slavic","Volkov Volkova Petrov Orlov Kovac Sokol Krol Belova Novak Kowalska"),("Mediterranean","Romano Marchetti Ferrara Santoro Bellini Greco Conti Russo Moretti Sala Brandi Lanza Fiore Bianchi Falcone Valentino Vitale Grimaldi"),
("white","Brennan Walsh Byrne Flynn Corrigan MacRae MacLeod Doyle Murphy O'Shea O'Dell Dufort Laurent Noir Swann Fairwood")]
HM={w:e for e,l in HINT for w in l.split() if not w.endswith(":x")}
WARD={ # hero f, hero m, love f, love m, villain f, villain m
"BIL":("cream blouse and blazer","plain white shirt and dark jacket","navy tailored dress with sleeves","charcoal three-piece suit","ivory power suit and pearls","black pinstripe suit"),
"REV":("black high-neck coat","dark wool overcoat","burgundy turtleneck","grey suit and loosened tie","emerald velvet suit jacket and gold brooch","midnight blue tuxedo"),
"WOLF":("brown leather jacket over a knit sweater","worn denim jacket","forest green cloak","black leather jacket and henley shirt","silver fur-collared coat","heavy dark fur-collared coat"),
"VAMP":("dark velvet jacket","corduroy jacket and scarf","deep purple velvet dress with long sleeves","black velvet frock coat","black velvet high-neck Victorian coat dress","long black coat with silver buttons"),
"MOB":("red silk blouse and black blazer","brown suit and glasses","wine red coat","black suit with open collar","white fur-collared coat and dark glasses","grey double-breasted suit and gold ring"),
"WED":("elegant white wedding dress with long lace sleeves","cream suit","pale blue dress with sleeves","classic black tuxedo","lilac skirt suit and brooch","beige linen suit"),
"SEC":("oatmeal sweater and long coat","navy peacoat","green knit cardigan","grey wool coat and scarf","sharp white coat dress","camel coat and black turtleneck"),
"HID":("plain work uniform with rolled sleeves","simple work shirt and apron","smart grey coat","dark jacket and white shirt","black tailored dress with sleeves","navy suit and lapel pin"),
"THR":("grey hooded jacket","dark raincoat","mustard raincoat","navy shirt and shoulder holster","black turtleneck and gloves","dark overcoat and thin glasses"),
"ROY":("embroidered green period gown with long sleeves","blue embroidered court coat","crimson velvet period gown with long sleeves","dark brocade doublet with a silver chain","black and gold high-collared court gown","black court robes with gold trim"),
"SCI":("sleek white futuristic jacket","grey flight suit","silver high-collared jumpsuit","dark futuristic coat","sharp metallic high-collared coat","black minimalist uniform"),
"UND":("faded sports jacket","old work jacket","denim shirt","flannel shirt and canvas jacket","bright designer blazer","shiny grey suit and wide tie"),
}
STYLE={"BIL":"luxury, warm gold and black, city lights","REV":"dark red accents, dramatic shadows, candlelight","WOLF":"moonlit blue forest tones, mist","VAMP":"gothic, deep purple and candle glow","MOB":"noir, smoky amber light","WED":"romantic soft light, white flowers","SEC":"nostalgic golden hour, soft rain","HID":"cool teal shadows, single warm light","THR":"cold blue suspense lighting, hard shadows","ROY":"lavish period drama, candlelight and velvet","SCI":"neon cyan and magenta, futuristic","UND":"gritty warm backlight, sweat and dust"}
def look(rnd,name,g,role,genre):
    old=any(w in name for w in("Dowager","Queen Mother","Aunt","Old ","Don Ettore","Mother June","Maaji","Winifred","Agnes Potter"))
    age={"h":rnd.randint(28,36),"l":rnd.randint(30,39),"v":rnd.randint(36,52)}[role]
    if old: age=62
    e=next((HM[w] for w in name.split()[::-1] if w in HM),None) or rnd.choice(ANY)
    if "|" in e: e=e.split("|")[g=="m"]
    hair=rnd.choice(HAIR_F if g=="f" else HAIR_M)
    if e in("Black","South Asian","East Asian","Middle Eastern","Latina","Latino"):
        ok=[h for h in(HAIR_F if g=="f" else HAIR_M) if not any(b in h for b in("blond","copper","auburn","platinum","sandy","chestnut","ash"))]; hair=rnd.choice(ok)
    if e=="East Asian" and g=="f": hair=rnd.choice(["long straight black hair","black hair in an elegant updo","shoulder-length black hair swept back","long black layered hair"])
    if old: hair="silver hair and deep wrinkles"
    k={"h":0,"l":2,"v":4}[role]+(g=="m")
    return f"{age} year old {e} {'man' if g=='m' else 'woman'}, {hair}, wearing {WARD[genre][k]}"
# The shows that ship. The numbers are fixed because the footage is stored under them; add one here to bring a show back.
KEEP={2,3,7,11,16, 31,22,23,25,28, 41,42,43,44,49, 61,62,63,66,69, 81,83,84,85,86, 111,112,114,115,118, 122,131,132,135,137, 141,148,143,151,154,
167,168,171,172,176, 183,184,189,193,194, 201,202,204,211,215, 221,226,228,238,237}
n=0; out=[]
for f in sorted(glob.glob(here+"/shows?.txt")):
    for l in open(f,encoding="utf-8"):
        p=l.strip().split("|")
        if len(p)<12: continue
        n+=1
        if n not in KEEP: continue
        rnd=random.Random(n*77)
        g,t,log,h,lo,v,a,b,sec,sch,clue,tw=p
        lk=[look(rnd,x[:-2],x[-1],r,g) for x,r in((h,"h"),(lo,"l"),(v,"v"))]
        if lk[0].split(",")[1]==lk[1].split(",")[1] and h[-1]==lo[-1]: lk[1]=lk[1].replace(lk[1].split(",")[1]," dark blond hair" if h[-1]=="m" else " long copper hair")
        out.append("|".join([str(n),g,t,log,h,lk[0],lo,lk[1],v,lk[2],a,b,sec,sch,clue,tw,STYLE[g]]))
open(here+"/../app/src/main/assets/shows.txt","w",encoding="utf-8").write("\n".join(out)+"\n"); print(len(out),"shows")
