"""Extract decoded source frames by exact CFR index or actual PTS; never resample fps."""
import argparse
import bisect
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
from fractions import Fraction

ROOT=Path(__file__).resolve().parents[2]
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--video',default='docs/research/prison/video/normal-playthrough-original.mp4')
parser.add_argument('--output',required=True)
parser.add_argument('--seconds',type=Fraction,nargs='+',required=True)
parser.add_argument('--timing',choices=['auto','pts'],default='auto',help='Force decoded presentation timestamps when a source rate needs independent confirmation.')
parser.add_argument('--crop',type=int,nargs=4,metavar=('X','Y','WIDTH','HEIGHT'),help='Retain a pixel crop for OCR; record the crop without resizing or fps conversion.')
args=parser.parse_args()
video=(ROOT/args.video).resolve();out=(ROOT/args.output).resolve()
assert out.is_relative_to(ROOT/'build/prison') and not out.exists(),'Choose a new evidence directory inside build/prison.'
ffmpeg=shutil.which('ffmpeg') or '/opt/homebrew/bin/ffmpeg'
ffprobe=str(Path(ffmpeg).with_name('ffprobe'))
info=json.loads(subprocess.check_output([ffprobe,'-v','error','-select_streams','v:0','-show_entries',
    'stream=width,height,r_frame_rate,avg_frame_rate,nb_frames,duration','-of','json',str(video)]))['streams'][0]
rate=Fraction(info['r_frame_rate'])
assert 0<rate<=240 and all(t>=0 for t in args.seconds)
constant=args.timing!='pts' and rate==Fraction(info['avg_frame_rate'])
if constant:
    indices=sorted({int(t*rate) for t in args.seconds})
    assert all(t*rate==int(t*rate) for t in args.seconds),'Use exact source frame timestamps.'
    stamps={i:Fraction(i,1)/rate for i in indices}
    requested={i:[float(stamps[i])] for i in indices}
else:
    # Container averages can differ or frames can have variable timestamps. Preserve decoded
    # frame indices and actual PTS instead of silently assuming seconds*nominal_fps.
    frames=json.loads(subprocess.check_output([ffprobe,'-v','error','-select_streams','v:0',
        '-show_frames','-show_entries','frame=best_effort_timestamp_time','-of','json',str(video)]))['frames']
    times=[Fraction(f['best_effort_timestamp_time']) for f in frames]
    assert all(a<b for a,b in zip(times,times[1:])),'Require increasing decoded presentation times.'
    requested={}
    for t in args.seconds:
        i=bisect.bisect_left(times,t);assert i<len(times),'Requested timestamp is after the last frame.'
        requested.setdefault(i,[]).append(float(t))
    indices=sorted(requested);stamps={i:times[i] for i in indices}
assert stamps[indices[-1]]<Fraction(info['duration'])
out.mkdir(parents=True)
def selection_expression(values):
    if len(values)==1:return r'eq(n\,%d)'%values[0]
    middle=len(values)//2
    return '('+selection_expression(values[:middle])+'+'+selection_expression(values[middle:])+')'
select=selection_expression(indices)
filters='select='+select
if args.crop:
    x,y,width,height=args.crop
    assert x>=0 and y>=0 and width>0 and height>0 and x+width<=info['width'] and y+height<=info['height']
    filters+=f',crop={width}:{height}:{x}:{y}'
subprocess.run([ffmpeg,'-hide_banner','-loglevel','error','-i',str(video),'-vf',filters,
    '-fps_mode','vfr','-frames:v',str(len(indices)),str(out/'frame-%04d.png')],check=True)
files=sorted(out.glob('frame-*.png'));assert len(files)==len(indices)
rows=[]
for ordinal,(index,path) in enumerate(zip(indices,files),1):
    rows.append(dict(ordinal=ordinal,source_frame=index,seconds=float(stamps[index]),requested_seconds=requested[index],
        file=str(path.relative_to(ROOT)),sha256=hashlib.sha256(path.read_bytes()).hexdigest()))
manifest=dict(source_video=str(video.relative_to(ROOT)),source_video_sha256=hashlib.sha256(video.read_bytes()).hexdigest(),
    cfr_fps=str(rate) if constant else None,nominal_fps=str(rate),
    source_dimensions=[info['width'],info['height']],pixel_crop=args.crop,
    selection='Exact decoded source frame index, zero based. No fps resampling.' if constant else
        'First decoded source frame at/after each requested timestamp, selected by its actual PTS. No fps resampling.',frames=rows)
(out/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(dict(frames=len(rows),manifest=str((out/'manifest.json').relative_to(ROOT)))))
