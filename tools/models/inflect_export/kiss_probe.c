/* Host / NDK glue. Link with upstream kiss_fft.c and kiss_fftr.c (float). */
#include "kiss_fftr.h"
#include <stdlib.h>
#include <math.h>
int spectrum(const float *x,int frames,const float *window,float *mag,float *phase){
 kiss_fftr_cfg cfg=kiss_fftr_alloc(20,0,NULL,NULL);if(!cfg)return -1;
 for(int j=0;j<frames;j++){float w[20];kiss_fft_cpx y[11];for(int t=0;t<20;t++)w[t]=x[j*5+t]*window[t];kiss_fftr(cfg,w,y);
 for(int k=0;k<11;k++){int i=k*frames+j;mag[i]=hypotf(y[k].r,y[k].i);phase[i]=atan2f(y[k].i,y[k].r);}}
 kiss_fft_free(cfg);return 0;
}
