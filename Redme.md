🧩 วิธีใช้งานบน Termux (ทีละขั้น)
① ติดตั้งสิ่งที่จำเป็น
pkg update -y && pkg upgrade -y
pkg install python -y
pip install requests


(ถ้าอยากให้ Termux เข้าถึง SD Card หรือ Internal Storage)

termux-setup-storage

② สร้างไฟล์และวางโค้ด
nano app.py
# วางโค้ดด้านบน
# กด Ctrl+O → Enter → Ctrl+X เพื่อบันทึก

③ รันแบบธรรมดา
python app.py


ถ้าเห็นแบบนี้ แสดงว่าทำงานแล้ว ✅

🎯 Target: 10.00 GB | Throttle: 2.0 Mbps (~0.25 MB/s)
เริ่มดาวน์โหลด... (Ctrl+C เพื่อหยุด)

📶 12.00 MB / 10.00 GB (0.12%) | 2.00 Mbps | ETA 680.0 min

④ รันแบบ background (ไม่หลับ ไม่ดับ)
termux-wake-lock
nohup python app.py > /sdcard/consume_log.txt 2>&1 &
tail -f /sdcard/consume_log.txt


✅ จะทำงานแม้ปิดหน้าจอ
✅ log จะเก็บไว้ที่ /sdcard/consume_log.txt

เมื่อเสร็จแล้ว (หรืออยากหยุด):

termux-wake-unlock

📊 ถ้าอยากตรวจสอบปริมาณ Data จริง

ใน Termux:

pkg install nload -y
nload wlan0


(หรือ rmnet_data0 แล้วแต่ชื่อ network interface)

หรือใช้แอป:

Network Monitor Mini (แสดงบนหน้าจอ)

GlassWire / NetGuard (ดู per-app usage)