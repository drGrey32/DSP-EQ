import numpy as np, matplotlib; matplotlib.use('Agg'); import matplotlib.pyplot as plt
fs=48000; f=np.logspace(np.log10(20),np.log10(20000),600)
def peak(f0,g,q):
    A=10**(g/40); w=2*np.pi*f0/fs; al=np.sin(w)/(2*q)
    b=[1+al*A,-2*np.cos(w),1-al*A]; a=[1+al/A,-2*np.cos(w),1-al/A]
    z=np.exp(-1j*2*np.pi*f/fs); H=(b[0]+b[1]*z+b[2]*z*z)/(a[0]+a[1]*z+a[2]*z*z); return 20*np.log10(abs(H))
def shelf(f0,g,q,high):
    A=10**(g/40); w=2*np.pi*f0/fs; al=np.sin(w)/(2*q); c=np.cos(w); s=2*np.sqrt(A)*al
    if high: b=[A*((A+1)+(A-1)*c+s),-2*A*((A-1)+(A+1)*c),A*((A+1)+(A-1)*c-s)]; a=[(A+1)-(A-1)*c+s,2*((A-1)-(A+1)*c),(A+1)-(A-1)*c-s]
    z=np.exp(-1j*2*np.pi*f/fs); H=(b[0]+b[1]*z+b[2]*z*z)/(a[0]+a[1]*z+a[2]*z*z); return 20*np.log10(abs(H))
def raw(rows): return sum(peak(fr,g-12,(q+6)/10) for fr,g,q in rows)
dec5=raw([(30,8,14),(50,9,14),(80,10,14),(125,11,14),(200,10,14),(320,10,14),(500,11,34),(800,10,14),(1000,9,14),(1250,9,14),(2000,10,14),(3000,10,14),(5000,9,9),(8000,10,14),(12000,8,14),(16000,9,14)])
dec17=raw([(37,17,6),(140,9,4),(900,10,2),(3500,10,6),(7000,9,15),(10000,10,1),(100,12,1),(10000,12,1)])
auto17=peak(44.949,4.5,.9)+peak(247.218,-4.5,4.3)+peak(605.622,3,4.3)+peak(1211.872,-3.5,4.3)+peak(2223.592,-3,6)+peak(3430.359,-2.2,6)+peak(4322.729,-6.6,1.1)+peak(8164.106,-2.3,6)
rec=peak(55,4.5,.9)+peak(140,-3.5,1.2)+peak(900,-2.5,.9)+peak(3500,-2,1.4)+peak(7000,-3,2.5)+shelf(10000,-2.5,.7,True)
C=[('1. 5 Dec 15:40 — stock equalizer app, "All", Customize\n    (read over ADB; your screenshot at 15:42 shows the same)',dec5,'#1f77b4'),
   ('2. 17 Dec 05:24 — what the stock equalizer app showed\n    (written by Soundstage 0.3.1; +5 dB at 37 Hz)',dec17,'#d62728'),
   ('3. "Recommended v3, WRX HK" — the app\'s built-in preset\n    (+4.5 dB at 55 Hz)',rec,'#2ca02c'),
   ('4. 5 Dec — "Front Left/Front Right" banks: flat 0 dB',f*0,'#7f7f7f'),
   ('5. "Auto-tune 17 Dec" — your exported preset (the real curve)',auto17,'#9467bd')]
fig,ax=plt.subplots(figsize=(13,6.5),dpi=110)
for n,y,c in C: ax.semilogx(f,y,lw=2.6,label=n,color=c)
ax.axhline(0,color='k',lw=.6); ax.set_xlim(20,20000); ax.set_ylim(-10,10); ax.grid(True,which='both',alpha=.3)
ax.set_xticks([20,50,100,200,500,1000,2000,5000,10000,20000]); ax.set_xticklabels(['20','50','100','200','500','1k','2k','5k','10k','20k'])
ax.set_xlabel('Frequency (Hz)'); ax.set_ylabel('Gain (dB)'); ax.set_title('Every equalizer curve on record for your head unit (repository and logs)')
ax.legend(loc='upper right',fontsize=10,framealpha=.95); fig.tight_layout(); fig.savefig('/home/user/DSP-EQ/docs/eq-history/eq-curves.png')
