#!/data/data/com.termux/files/usr/bin/env python3
# ✅ ใช้ได้ทั้ง Termux (Android), Windows, Linux
# 🚀 โหลดเต็มสปีดจริง ไม่มีจำกัดความเร็ว (ไม่สน Limit โปร)

import requests
import time
import os

def human_readable(nbytes: int) -> str:
    """แปลงหน่วย bytes → KB / MB / GB"""
    for unit in ['B','KB','MB','GB','TB']:
        if nbytes < 1024.0 or unit == 'TB':
            return f"{nbytes:.2f} {unit}"
        nbytes /= 1024.0
    return f"{nbytes:.2f} B"
def human_readable_GB(nbytes: int) -> str:
    for unit in ['B','KB','MB','GB','TB']:
        if nbytes < 1024.0 or unit == 'TB':
            if unit == 'MB':
                  nbytes /= 1024.0
                  unit = 'GB'
            return f"{nbytes:.4f} {unit}"
        nbytes /= 1024.0
    return f"{nbytes:.2f} B"
def download_until(target_bytes, urls, chunk_size=64*1024, show_progress=True):
    """ดาวน์โหลดวนจากหลาย URL จนถึง target_bytes"""
    total_downloaded = 0
    start_time = time.time()
    url_index = 0

    print(f"🎯 Target: {human_readable(target_bytes)} (ไม่มีการจำกัดความเร็ว)")
    print("เริ่มดาวน์โหลดเต็มสปีด... (กด Ctrl+C เพื่อหยุด)\n")

    try:
        while total_downloaded < target_bytes:
            url = urls[url_index % len(urls)]
            url_index += 1
            try:
                # ✅ ปิดตรวจสอบ SSL (ปลอดภัยเฉพาะไฟล์ test)
                with requests.get(url, stream=True, timeout=30, verify=False) as r:
                    r.raise_for_status()
                    # ✅ เขียนข้อมูลทิ้งไปที่ os.devnull (ไม่กินพื้นที่)
                    with open(os.devnull, "ab") as fout:
                        for chunk in r.iter_content(chunk_size=chunk_size):
                            if not chunk:
                                continue
                            remaining = target_bytes - total_downloaded
                            if remaining <= 0:
                                break
                            to_write = chunk if len(chunk) <= remaining else chunk[:remaining]
                            fout.write(to_write)
                            total_downloaded += len(to_write)

                            # 🟢 ไม่มี throttle ไม่มี sleep

                            if show_progress:
                                elapsed_now = time.time() - start_time
                                speed_effective = (total_downloaded / elapsed_now) * 8 / (1024*1024)
                                pct = total_downloaded / target_bytes * 100
                                eta = (target_bytes - total_downloaded) / ((speed_effective*1024*1024)/8) if speed_effective > 0 else 0
                                print(f"\r📶 {human_readable(total_downloaded)}/{human_readable_GB(total_downloaded)}/{human_readable(target_bytes)} ({pct:.2f}%) | {speed_effective:.2f} Mbps | ETA {eta/60:.1f} min ", end="")
                            if total_downloaded >= target_bytes:
                                break
            except Exception as e:
                print(f"\n❌ Error: {e}, ลอง URL ถัดไป...")
                continue

        print("\n✅ เสร็จสิ้นแล้ว!")
        total_elapsed = time.time() - start_time
        avg_speed = (total_downloaded / total_elapsed) * 8 / (1024*1024)
        print(f"🕓 ใช้เวลา {total_elapsed/3600:.2f} ชั่วโมง, ความเร็วเฉลี่ย {avg_speed:.2f} Mbps")

    except KeyboardInterrupt:
        print("\n⛔ หยุดโดยผู้ใช้")

if __name__ == "__main__":
    # ✅ ใช้ URL ทดสอบที่ไม่ต้องใช้ SSL
    urls = [
        "http://speedtest.tele2.net/100MB.zip",
        "http://speedtest.tele2.net/1GB.zip",
        "http://ipv4.download.thinkbroadband.com/100MB.zip",
        "http://ipv4.download.thinkbroadband.com/512MB.zip"
    ]

    # ✅ ตั้งเป้าหมายให้ใช้เน็ตหมดเท่านี้
    target_gb = 10     # ปรับได้ เช่น 10GB, 20GB
    target_bytes = int(target_gb * 1024**3)

    download_until(
        target_bytes=target_bytes,
        urls=urls,
        show_progress=True
    )
