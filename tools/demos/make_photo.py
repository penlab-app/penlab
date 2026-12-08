import subprocess, os
FF=os.environ["FFMPEG"]
W,H=1200,900
cx,cy,r=600,440,230
# shared: d2 = normalised distance^2 from the apple centre; lam = Lambert term; spec = highlight
pre=(f"st(0,(X-{cx})/{r});st(1,(Y-{cy})/{r}*1.05);st(2,ld(0)*ld(0)+ld(1)*ld(1));"
     f"st(3,sqrt(max(0,1-ld(2))));st(4,max(0,-0.45*ld(0)-0.55*ld(1)+0.70*ld(3)));"
     f"st(5,pow(ld(4),40));"
     # shadow on the table: soft ellipse
     f"st(6,hypot((X-650)/290,(Y-680)/55));st(7,1-0.55*max(0,min(1,(1.25-ld(6))/0.6)));"
     # wall vs table and wood grain
     f"st(8,gt(Y,600));st(9,0.92+0.08*sin(Y*0.21+sin(X*0.013)*3));")
def plane(apple, wall, wood, spec):
    return (pre + f"if(lt(ld(2),1),min(255,{apple}*(0.22+0.9*ld(4))+{spec}*ld(5)),"
            f"if(ld(8),{wood}*ld(9)*ld(7),{wall}*(0.9+0.1*Y/600)))")
expr=":".join([f"r='{plane(196,226,168,240)}'", f"g='{plane(38,214,116,230)}'", f"b='{plane(32,198,74,220)}'"])
out=subprocess.check_output(["wslpath","-w",os.path.abspath("ball.jpg")],text=True).strip()
subprocess.run([FF,"-hide_banner","-loglevel","error","-y","-f","lavfi","-i",f"color=c=black:s={W}x{H}:d=1,format=rgb24",
  "-vf",f"geq={expr},noise=alls=4:allf=t,gblur=sigma=0.6,format=yuvj444p","-frames:v","1","-q:v","3",out],check=True)
print(os.path.getsize("ball.jpg"))
