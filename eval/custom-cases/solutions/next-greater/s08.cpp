#include <iostream>
#include <vector>

int main() {
  int n;
  if (!(std::cin >> n)) return 0;
  std::vector<long long> a(n), ans(n, -1);
  for (int i = 0; i < n; ++i) {
    std::cin >> a[i];
  }
  std::vector<int> idxBuf(n);
  int top = 0;
  for (int i = 0; i < n; ++i) {
    while (top > 0 && a[idxBuf[top - 1]] < a[i]) {
      --top;
      ans[idxBuf[top]] = a[i];
    }
    idxBuf[top++] = i;
  }
  for (int i = 0; i < n; ++i) {
    std::cout << ans[i] << (i + 1 == n ? '\n' : ' ');
  }
  return 0;
}
