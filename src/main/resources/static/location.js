const form = document.querySelector('#student-location');

if (form) {
    const button = form.querySelector('[data-location-button]');
    const status = form.querySelector('[data-location-status]');
    button.addEventListener('click', () => {
        if (!window.isSecureContext || !navigator.geolocation) {
            status.textContent = 'Mở trang bằng HTTPS hoặc localhost để dùng vị trí.';
            return;
        }
        status.textContent = 'Đang lấy vị trí…';
        button.disabled = true;
        navigator.geolocation.getCurrentPosition(
            ({coords: {latitude, longitude, accuracy}}) => {
                form.elements.latitude.value = latitude;
                form.elements.longitude.value = longitude;
                form.elements.accuracy.value = accuracy;
                status.textContent = 'Đang kiểm tra vùng điểm danh…';
                form.requestSubmit();
                button.disabled = false;
            },
            (error) => {
                status.textContent = error.code === 1
                    ? 'Bạn chưa cấp quyền vị trí. Mở cài đặt quyền của trang rồi thử lại.'
                    : 'Chưa lấy được vị trí. Hãy bật dịch vụ vị trí và thử lại.';
                button.disabled = false;
            },
            {enableHighAccuracy: true, timeout: 15000, maximumAge: 0}
        );
    });
}
