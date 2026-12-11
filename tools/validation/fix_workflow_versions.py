import glob

from ci_action_pins import pin_workflow_actions


def fix_workflows():
    updated = 0
    for path in sorted(glob.glob('.github/workflows/*.yml')):
        with open(path, 'r', encoding='utf-8') as f:
            content = f.read()
        new_content = pin_workflow_actions(content)
        if new_content != content:
            with open(path, 'w', encoding='utf-8') as f:
                f.write(new_content)
            updated += 1
            print(f'Updated {path}')
    print(f'Total workflow files updated: {updated}')

if __name__ == '__main__':
    fix_workflows()
