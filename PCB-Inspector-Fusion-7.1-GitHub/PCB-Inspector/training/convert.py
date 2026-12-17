"""Convert the two trained PCB Inspector optical CNNs for the Java runtime."""
import json, struct, sys
from pathlib import Path
from train import write_array, ROOT
for name in ['real','color']:
    source=Path(sys.argv[1])/(name+'-weights.js')
    model=json.loads(source.read_text().split('=',1)[1].strip(' ;\n'))
    with (ROOT/'models'/(name+'.bin')).open('wb') as f:
        f.write(struct.pack('>i',model['size']))
        for l in model['layers']:
            f.write(struct.pack('>iiii',l['inC'],l['outC'],l['stride'],l['dilation']))
            write_array(f,l['weights'])
            write_array(f,l['bias'])
        write_array(f,model['presence'])
        write_array(f,model['presenceBias'])
