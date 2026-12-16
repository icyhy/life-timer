from pathlib import Path
from hashlib import sha256
import re
import subprocess
import unittest


ROOT = Path(__file__).resolve().parents[1]
ASSET = ROOT / 'app/src/main/assets/lake.html'
HOST = ROOT / 'app/src/main/java/org/lifetimer/app/DreamLake.kt'


class LakeContract(unittest.TestCase):
    def test_local_document_is_not_replaced_by_denial_response(self):
        code = HOST.read_text().split('override fun shouldInterceptRequest',1)[1].split('override fun onPageFinished')[0]
        self.assertIn('request.isForMainFrame', code)
        self.assertIn('request.url.toString() == LAKE_ORIGIN', code)
        self.assertIn('WebResourceResponse("text/html"', code)
        self.assertIn('WebResourceResponse("text/plain"', code)

    def test_android_boundary(self):
        self.assertTrue(HOST.is_file(), 'missing DreamLake host')
        host = HOST.read_text()
        for required in ['internal fun DreamLake(', 'AndroidView(', 'BackHandler(', '返回',
                         'MotionDurationScale', 'calculateRecommendedTimeoutMillis', 'dream.copy(',
                         'createWebMessageChannel()', 'postWebMessage(', 'matchEntire(',
                         'allowFileAccess = false', 'allowContentAccess = false',
                         'domStorageEnabled = false', 'blockNetworkLoads = true',
                         'shouldOverrideUrlLoading', 'shouldInterceptRequest', 'assets.open("lake.html")',
                         'onPause()', 'onResume()', 'removeObserver(', 'destroy()']:
            self.assertIn(required, host)
        self.assertEqual(re.findall(r'loadUrl\((.*?)\)', host), ['LAKE_ORIGIN'])
        for forbidden in ['addJavascriptInterface', 'evaluateJavascript', 'file://']:
            self.assertNotIn(forbidden, host)
        self.assertNotIn('port !== channel', host, 'WebView can wrap the same port in a new callback object')
        pattern = re.search(r'visualSettings = Regex\("([^"]+)"\)', host).group(1)
        for valid in ['paint:auto:false', 'flat:night:true']:
            self.assertTrue(re.fullmatch(pattern, valid))
        for invalid in ['flat:auto:1', 'paint:summer:false', 'exit', 'flat:day:true:extra']:
            self.assertFalse(re.fullmatch(pattern, invalid))

    def test_approved_scene_and_tracks(self):
        self.assertTrue(ASSET.is_file(), 'approved lake asset missing')
        page = ASSET.read_text()
        for start, end, approved_digest in [
            ('function surface', "const view=document.querySelector('#view'),styleMenu",
             '558632e598db994722c5928ada7eb35df573ca94e4e849db45fe9abb3337c516'),
            (' function envelope', ' function sync()', '01c050befc561e5725caf380980bb4e8a0bfc75110689a47e7530e073d22e92d'),
            (' const now=new Date()', ' motion.textContent=', 'af50d1f99c0dbbc2990636a43f728177a283107f570eb945c208cd969d77c1a8'),
        ]:
            self.assertEqual(sha256(page[page.index(start):page.index(end)].encode()).hexdigest(), approved_digest, start)
        self.assertIn("form-action 'none'", page)
        scripts = re.findall(r'<script>(.*?)</script>', page, re.S)
        self.assertTrue(scripts)
        subprocess.run(['node', '--check'], input='\n'.join(scripts), text=True, check=True)

    def test_page_session(self):
        page = ASSET.read_text()
        self.assertIn('event.ports[0]', page, 'no private host channel')
        scripts = re.findall(r'<script>(.*?)</script>', page, re.S)
        # Run the shipped controller and audio code; substitute only canvas and browser APIs.
        controls = scripts[0].split('}return frame;\n}', 1)[1]
        setup = r'''
const assert = require('node:assert/strict');
const window = globalThis, listeners = {}, nodes = {}, frames = new Set(), scenes = [], sent = [];
function listen(name, fn) { (listeners[name] ||= []).push(fn); }
function fire(name, event={}) { for (const fn of listeners[name] || []) fn(event); }
window.addEventListener = listen;
window.dispatchEvent = event => fire(event.type, event);
function node(id) { return nodes[id] ||= {style:{}, dataset:{}, classList:{add(){},remove(){},toggle(){}},
    setAttribute(k,v){this[k]=v}, addEventListener:listen}; }
const document = {body:node('body'), hidden:false, querySelector:node, getElementById:id=>node('#'+id), addEventListener:listen};
const media = {matches:false,addEventListener:listen}; globalThis.matchMedia = ()=>media;
let innerWidth=320, innerHeight=660, devicePixelRatio=2;
let serial=0; globalThis.requestAnimationFrame=()=>{frames.add(++serial); return serial};
globalThis.cancelAnimationFrame=id=>frames.delete(id); globalThis.setTimeout=()=>++serial;
function lake(...args){scenes.push(args);return ()=>{}}
let contexts=0,suspends=0; window.AudioContext=class {
    constructor(){contexts++} createGain(){return {gain:{setTargetAtTime(){}},connect(){}}}
    resume(){return Promise.resolve()} suspend(){suspends++;return Promise.resolve()}
};
'''
        checks = r'''{
assert.equal(contexts,0); assert.equal(frames.size,0);
const port={postMessage:value=>sent.push(value)};
const title='</h1><script>unsafe & 梦';
fire('message',{ports:[port],data:JSON.stringify({title,style:'flat',light:'dusk',still:true,active:true,reduced:false})});
assert.equal(node('h1').textContent,title); assert.equal(frames.size,0); assert.equal(contexts,0);
assert.deepEqual(scenes.pop().slice(3),['dusk','summer']); assert.equal(styleMenu.value,'flat');
assert.deepEqual(sent,[]); motion.onclick(); assert.equal(frames.size,1);
styleMenu.value='paint'; styleMenu.onchange(); lightMenu.value='auto'; lightMenu.onchange();
assert.deepEqual(sent,['flat:dusk:false','paint:dusk:false','paint:auto:false']);
function state(active,reduced){port.onmessage({data:JSON.stringify({active,reduced})})}
state(true,true); assert.equal(frames.size,0); assert.equal(motion.disabled,true);
state(true,false); assert.equal(frames.size,1); media.matches=true; fire('change'); assert.equal(frames.size,0);
media.matches=false; fire('change'); assert.equal(frames.size,1);
const music=node('#music'), water=node('#ambient');
assert.equal(music.textContent,'背景音乐 · 关'); assert.equal(water.textContent,'环境音 · 关');
node('#musicVol').oninput(); assert.equal(contexts,0);
music.onclick(); assert.equal(music.textContent,'背景音乐 · 开'); assert.equal(water.textContent,'环境音 · 关');
water.onclick(); assert.equal(water.textContent,'环境音 · 开');
water.onclick(); assert.equal(water.textContent,'环境音 · 关');
assert.equal(contexts,1); state(false,false);
assert.equal(frames.size,0); assert.ok(suspends>0);
innerWidth=660; innerHeight=320; state(true,false); assert.equal(scenes.pop()[0],true);
document.hidden=true; fire('visibilitychange'); assert.equal(frames.size,0); assert.ok(suspends>=2);
document.hidden=false; fire('visibilitychange'); assert.equal(frames.size,1);
assert.equal(sent.length,3);
}
'''
        subprocess.run(['node'], input='\n'.join([setup, controls, *scripts[1:], checks]), text=True, check=True)


if __name__ == '__main__':
    unittest.main()
