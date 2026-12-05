# Model: series capacitor (Bass Blocker) + Kicker KSC270 electromechanical circuit.
# Prints the cap effect, phase and the combined acoustic shape. Assumed parameters: see docs/ACOUSTICS.md 3a.
import numpy as np
f=np.array([150,200,250,300,350,400,500,600,700,800,1000,1300,1600,2000,3000,5000])
def model(C=66e-6,Re=3.3,Le=0.05e-3,Fs=320,Qms=4.0,Qes=4.0,heat=1.0):
    Re=Re*heat; w=2*np.pi*f; ws=2*np.pi*Fs
    # mechanical as electrical-equivalent parallel RLC (impedance seen at terminals)
    Rp=Re*Qms/Qes            # peak resistance added at Fs
    Lp=Re/(Qes*ws); Cp=Qes/(Re*ws)
    Zmot=1/(1/Rp+1/(1j*w*Lp)+1j*w*Cp)
    Zs=Re+1j*w*Le+Zmot
    Zc=1/(1j*w*C) if C else 0
    # acoustic output ~ voltage across motional branch * j w (velocity->pressure in near field / IB, radiation ∝ jw*u, u ∝ V_mot)
    I=1/(Zs+Zc); Vmot=I*Zmot
    return Zs, Vmot*1j*w
Zs,p0=model(C=None)
for lab,kw in [('66uF nominal',{}),('66uF -20% (53uF)',{'C':53e-6}),('66uF +10% (73uF)',{'C':73e-6}),('hot coil +30% Re',{'heat':1.3}),('Qts 1.7 (Qes 2.9)',{'Qes':2.9})]:
    Z,p=model(**kw); r=20*np.log10(abs(p)/abs(p0)); ph=np.degrees(np.angle(p/p0))
    print(lab); print('  f   :',' '.join(f'{x:6d}' for x in f)); print('  dB  :',' '.join(f'{x:6.1f}' for x in r)); print('  deg :',' '.join(f'{x:6.0f}' for x in ph))
print('|Z| no cap:',' '.join(f'{abs(z):6.1f}' for z in Zs))
_,pn=model(); a=20*np.log10(abs(pn)); a0=20*np.log10(abs(p0))
# absolute acoustic shape (driver + cap) normalised to 5 kHz
print('driver alone shape (dB re 5k):',' '.join(f'{x:6.1f}' for x in a0-a0[-1]))
print('driver+cap shape   (dB re 5k):',' '.join(f'{x:6.1f}' for x in a-a[-1]))
for C in (47e-6,33e-6,22e-6):
    _,p=model(C=C); a=20*np.log10(abs(p)); print(f'{C*1e6:.0f}uF shape re 5k:',' '.join(f'{x:6.1f}' for x in a-a[-1]))
