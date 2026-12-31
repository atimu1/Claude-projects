"""Stand-ins for Groq (with real speech recognition) and Claude, so a whole spoken conversation can be tested."""
import glob, json, re, subprocess, sys, time, numpy as np, sherpa_onnx as so
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
d=glob.glob('sherpa-onnx-whisper-base.en')[0]
asr=so.OfflineRecognizer.from_whisper(encoder=d+'/base.en-encoder.int8.onnx',decoder=d+'/base.en-decoder.int8.onnx',tokens=d+'/base.en-tokens.txt',num_threads=2)
log=open('/tmp/shots/servers.txt','a',buffering=1)
class H(BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(s,*a): pass
    def do_POST(s):
        b=s.rfile.read(int(s.headers['Content-Length'])) if s.headers.get('Content-Length') else b''
        if 'transcriptions' in s.path:
            m=re.search(rb'filename="([^"]+)".*?\r\n\r\n(.*)\r\n--',b,re.S); name=m[1].decode(); open('/tmp/'+name,'wb').write(m[2])
            x=np.frombuffer(subprocess.run(['ffmpeg','-loglevel','error','-i','/tmp/'+name,'-ar','16000','-ac','1','-f','f32le','-'],capture_output=True).stdout,np.float32)
            st=asr.create_stream(); st.accept_waveform(16000,x); asr.decode_stream(st)
            log.write(f'GROQ {s.headers["Authorization"]} {name} {len(m[2])} bytes, {len(x)/16000:.1f} s -> {st.result.text!r}\n')
            return s.out(json.dumps({'text':st.result.text}).encode(),'application/json')
        q=json.loads(b); log.write('CLAUDE '+json.dumps({k:v for k,v in q.items() if k!='system'})+'\n')
        s.send_response(200); s.send_header('Content-Type','text/event-stream'); s.send_header('Connection','close'); s.end_headers()
        ans='About ten minutes for a firm yolk. Then cool it in cold water, so it peels easily.' if len(q['messages'])==1 else 'Six minutes gives you a soft one.' if len(q['messages'])<6 else 'Six minutes gives you a soft one. Put it straight into boiling water and start counting from there. A bigger egg needs about a minute more than a small one. Afterwards run it under cold water so it stops cooking.'
        for w in re.findall(r'\S+\s*',ans):
            s.wfile.write(('event: content_block_delta\ndata: '+json.dumps({'type':'content_block_delta','index':0,'delta':{'type':'text_delta','text':w}})+'\n\n').encode()); s.wfile.flush(); time.sleep(.05)
        s.wfile.write(b'data: {"type":"message_stop"}\n\n'); s.close_connection=True
    def out(s,b,t):
        s.send_response(200); s.send_header('Content-Type',t); s.send_header('Content-Length',str(len(b))); s.end_headers(); s.wfile.write(b)
ThreadingHTTPServer(('0.0.0.0',8099),H).serve_forever()
