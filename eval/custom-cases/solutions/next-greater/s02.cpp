#include <iostream>
#include <vector>
using namespace std;

int main() {
  int n;
  if (!(cin >> n)) return 0;
  vector<long long> a(n), ans(n, -1);
  for (int i = 0; i < n; ++i) {
    cin >> a[i];
  }
  vector<int> stack;
  for (int i = 0; i < n; ++i) {
    while (!stack.empty() && a[stack.back()] < a[i]) {
      ans[stack.back()] = a[i];
      stack.pop_back();
    }
    stack.push_back(i);
  }
  for (int i = 0; i < n; ++i) {
    cout << ans[i] << (i + 1 == n ? '\n' : ' ');
  }
  return 0;
}
