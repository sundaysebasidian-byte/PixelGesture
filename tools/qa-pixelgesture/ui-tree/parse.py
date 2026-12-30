"""Strict bounded actual self-target instrumentation result; no synthesized UI."""
import base64,re,xml.etree.ElementTree as ET
PKG="io.pixelgesture.qa.tree"
RUNNER=PKG+"/.UiTreeInstrumentation"
ATTRS={"text","resource-id","class","package","content-desc","enabled","clickable","checkable","checked","focusable","focused","scrollable","selected","bounds"}
BOOL=ATTRS-{"text","resource-id","class","package","content-desc","bounds"}
def need(x,m):
    if not x:raise ValueError(m)
def result(data):
    need(type(data) is bytes and 0<len(data)<=300000,"bounded instrumentation transcript")
    lines=data.decode("utf-8").splitlines();rows={};codes=[]
    for line in lines:
        if line.startswith("INSTRUMENTATION_RESULT: "):
            k,sep,v=line.removeprefix("INSTRUMENTATION_RESULT: ").partition("=")
            need(sep and k not in rows,"exact result keys")
            rows[k]=v
        elif line.startswith("INSTRUMENTATION_CODE: "):codes.append(line.removeprefix("INSTRUMENTATION_CODE: "))
        elif line.strip():raise ValueError("unexpected actual instrumentation output")
    need(codes==["-1"] and set(rows)=={"qa_status","qa_flag","qa_nodes","qa_tree"} and rows["qa_status"]=="ACTUAL_NON_SUPPRESSING_HIERARCHY" and rows["qa_flag"]=="1","actual exact successful non-suppressing instrumentation")
    need(re.fullmatch(r"[1-9][0-9]{0,3}",rows["qa_nodes"]) and int(rows["qa_nodes"])<=4096,"bounded exact node count")
    raw=base64.b64decode(rows["qa_tree"],validate=True)
    need(0<len(raw)<=180000 and base64.b64encode(raw).decode()==rows["qa_tree"] and b"<!DOCTYPE" not in raw.upper() and b"<!ENTITY" not in raw.upper(),"canonical bounded actual XML")
    tree=ET.fromstring(raw);need(tree.tag=="hierarchy" and not tree.attrib and len(tree)==1,"one active window hierarchy")
    count=0;stack=[(tree[0],0)]
    while stack:
        n,d=stack.pop();count+=1;need(d<=96 and n.tag=="node" and set(n.attrib)==ATTRS and all(n.get(k) in ("true","false") for k in BOOL) and not n.text and not n.tail,"actual exact node schema")
        b=re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]",n.get("bounds"));need(b is not None,"actual node bounds")
        l,t,r,b=map(int,b.groups());need(0<=l<=r<=4096 and 0<=t<=b<=4096,"actual bounded clipped node")
        stack.extend((child,d+1) for child in n)
    need(count==int(rows["qa_nodes"]),"actual complete node roster")
    return raw,tree,count
